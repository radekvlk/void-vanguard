import io
import json
import os
import sqlite3
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))


def _seed_legacy_db(db_path: str) -> None:
    conn = sqlite3.connect(db_path)
    conn.execute(
        """
        CREATE TABLE scores (
            player_id TEXT NOT NULL,
            mode TEXT NOT NULL,
            pilot_name TEXT NOT NULL,
            score INTEGER NOT NULL,
            difficulty TEXT NOT NULL,
            wave_reached INTEGER NOT NULL,
            sector_reached INTEGER NOT NULL,
            victory INTEGER NOT NULL DEFAULT 0,
            timestamp_ms INTEGER NOT NULL,
            updated_at_ms INTEGER NOT NULL,
            PRIMARY KEY (player_id, mode)
        );
        """
    )
    rows = [
        ("02a08a58-4482-44c5-aee7-5a77d05de32e", "CAMPAIGN", "BOB", 856430, "EASY", 4, 7, 1, 1700000000001, 1700000000001),
        ("other-player-id-1234", "CAMPAIGN", "ACE", 150700, "NORMAL", 4, 1, 0, 1700000000002, 1700000000002),
        ("heni-player-id-5678", "CLASSIC_1978", "HENI", 890, "EASY", 2, 1, 0, 1700000000003, 1700000000003),
    ]
    conn.executemany(
        """
        INSERT INTO scores (
            player_id, mode, pilot_name, score, difficulty,
            wave_reached, sector_reached, victory, timestamp_ms, updated_at_ms
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        rows,
    )
    conn.commit()
    conn.close()


class _FakeHandler:
    """Minimal harness to invoke LeaderboardHandler methods without opening sockets."""

    def __init__(self, handler_cls):
        self.handler_cls = handler_cls
        self.status = None
        self.payload = None

    def send_json(self, status: int, payload: dict) -> None:
        self.status = status
        self.payload = payload

    def submit(self, data: dict) -> tuple[int, dict]:
        self.handler_cls.handle_submit_score(self, data)
        return self.status, self.payload

    def rename(self, data: dict) -> tuple[int, dict]:
        self.handler_cls.handle_rename(self, data)
        return self.status, self.payload


class LeaderboardServerTest(unittest.TestCase):

    def setUp(self) -> None:
        self.tmpdir = tempfile.TemporaryDirectory()
        self.db_path = os.path.join(self.tmpdir.name, "test_leaderboard.db")
        _seed_legacy_db(self.db_path)

        os.environ["DB_PATH"] = self.db_path
        if "leaderboard_server" in sys.modules:
            sys.modules["leaderboard_server"]._conn.close()
            del sys.modules["leaderboard_server"]
        import leaderboard_server  # noqa: WPS433

        self.srv = leaderboard_server

    def tearDown(self) -> None:
        if hasattr(self, "srv") and self.srv._conn:
            self.srv._conn.close()
        if "leaderboard_server" in sys.modules:
            del sys.modules["leaderboard_server"]
        self.tmpdir.cleanup()

    def test_legacy_migration_preserves_rows_and_updates_primary_key(self) -> None:
        table_info = self.srv._conn.execute("PRAGMA table_info(scores)").fetchall()
        pk_cols = [
            row["name"]
            for row in sorted((r for r in table_info if r["pk"] > 0), key=lambda r: r["pk"])
        ]
        self.assertEqual(pk_cols, ["player_id", "mode", "difficulty"])

        # Re-running init_db must be idempotent
        self.srv.init_db(self.srv._conn)

        scores = self.srv.query_scores_by_mode()
        campaign = scores["CAMPAIGN"]
        classic = scores["CLASSIC_1978"]
        self.assertEqual(len(campaign), 2)
        self.assertEqual(campaign[0]["pilotName"], "BOB")
        self.assertEqual(campaign[0]["score"], 856430)
        self.assertEqual(campaign[0]["difficulty"], "EASY")
        self.assertEqual(campaign[1]["pilotName"], "ACE")
        self.assertEqual(campaign[1]["score"], 150700)
        self.assertEqual(campaign[1]["difficulty"], "NORMAL")
        self.assertEqual(len(classic), 1)
        self.assertEqual(classic[0]["pilotName"], "HENI")
        self.assertEqual(classic[0]["score"], 890)

    def test_separate_records_per_difficulty_for_same_player_and_scoped_ranking(self) -> None:
        bob_id = "02a08a58-4482-44c5-aee7-5a77d05de32e"
        h = _FakeHandler(self.srv.LeaderboardHandler)

        # Submit HARD score for BOB lower than BOB's EASY score (856430): must create a separate HARD record
        status, payload = h.submit(
            {
                "playerId": bob_id,
                "pilotName": "BOB",
                "score": 125000,
                "mode": "CAMPAIGN",
                "difficulty": "HARD",
                "waveReached": 3,
                "sectorReached": 2,
                "victory": False,
                "timestampMs": 1700000001000,
            }
        )
        self.assertEqual(status, 200)
        self.assertTrue(payload["updated"])
        self.assertEqual(payload["rank"], 1)  # #1 on CAMPAIGN HARD

        # Submit NORMAL score for BOB lower than ACE's 150700 -> rank #2 on NORMAL
        status, payload = h.submit(
            {
                "playerId": bob_id,
                "pilotName": "BOB",
                "score": 90000,
                "mode": "CAMPAIGN",
                "difficulty": "NORMAL",
                "waveReached": 2,
                "sectorReached": 1,
                "victory": False,
                "timestampMs": 1700000002000,
            }
        )
        self.assertEqual(status, 200)
        self.assertTrue(payload["updated"])
        self.assertEqual(payload["rank"], 2)

        # Lower HARD run (80000 < 125000) must NOT downgrade HARD, and must NOT touch EASY/NORMAL
        status, payload = h.submit(
            {
                "playerId": bob_id,
                "pilotName": "BOB",
                "score": 80000,
                "mode": "CAMPAIGN",
                "difficulty": "HARD",
                "waveReached": 1,
                "sectorReached": 1,
                "victory": False,
                "timestampMs": 1700000003000,
            }
        )
        self.assertEqual(status, 200)
        self.assertFalse(payload["updated"])
        self.assertEqual(payload["rank"], 1)

        # Higher HARD run (310000 > 125000) updates only HARD
        status, payload = h.submit(
            {
                "playerId": bob_id,
                "pilotName": "BOB",
                "score": 310000,
                "mode": "CAMPAIGN",
                "difficulty": "HARD",
                "waveReached": 4,
                "sectorReached": 4,
                "victory": False,
                "timestampMs": 1700000004000,
            }
        )
        self.assertEqual(status, 200)
        self.assertTrue(payload["updated"])

        # Rename must update all 3 records belonging to BOB
        status, payload = h.rename({"playerId": bob_id, "pilotName": "bob-2"})
        self.assertEqual(status, 200)
        bob_rows = [r for r in payload["scores"]["CAMPAIGN"] if r["playerId"] == bob_id]
        self.assertEqual(len(bob_rows), 3)
        self.assertTrue(all(r["pilotName"] == "BOB-2" for r in bob_rows))
        by_diff = {r["difficulty"]: r["score"] for r in bob_rows}
        self.assertEqual(by_diff, {"EASY": 856430, "NORMAL": 90000, "HARD": 310000})

        # Difficulty filter query
        hard_only = self.srv.query_scores_by_mode("CAMPAIGN", difficulty_filter="HARD")["CAMPAIGN"]
        self.assertEqual(len(hard_only), 1)
        self.assertEqual(hard_only[0]["score"], 310000)


if __name__ == "__main__":
    unittest.main()
