#!/usr/bin/env python3
"""Void Vanguard shared online leaderboard HTTP service.

Pure Python 3 stdlib + SQLite (WAL mode). Binds strictly to 127.0.0.1 and sits
behind Caddy HTTPS reverse proxy on the ARM VPS.
"""

from __future__ import annotations

import json
import os
import re
import sqlite3
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

HOST = os.environ.get("HOST", "127.0.0.1")
PORT = int(os.environ.get("PORT", "8090"))
DB_PATH = os.environ.get("DB_PATH", os.path.join(os.path.dirname(os.path.abspath(__file__)), "leaderboard.db"))

VALID_MODES = ("CLASSIC_1978", "CAMPAIGN", "ENDLESS")
VALID_DIFFICULTIES = ("EASY", "NORMAL", "HARD")
PLAYER_ID_RE = re.compile(r"^[A-Za-z0-9_-]{8,64}$")
MAX_BODY_BYTES = 16 * 1024
DEFAULT_LIMIT = 150
MAX_LIMIT = 300
RATE_WINDOW_SEC = 60.0
RATE_MAX_WRITES = 30

_db_lock = threading.Lock()
_rate_lock = threading.Lock()
_rate_buckets: dict[str, list[float]] = {}


def now_ms() -> int:
    return int(time.time() * 1000)


def sanitize_pilot_name(raw: object) -> str:
    if not isinstance(raw, str):
        return "ACE"
    cleaned = "".join(ch for ch in raw.strip().upper() if ("A" <= ch <= "Z") or ("0" <= ch <= "9") or ch in "-_")[:8]
    return cleaned if cleaned else "ACE"


def init_db(conn: sqlite3.Connection) -> None:
    conn.execute("PRAGMA journal_mode=WAL;")
    conn.execute("PRAGMA synchronous=NORMAL;")
    conn.execute(
        """
        CREATE TABLE IF NOT EXISTS scores (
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
            PRIMARY KEY (player_id, mode, difficulty)
        );
        """
    )

    table_info = conn.execute("PRAGMA table_info(scores)").fetchall()
    pk_pairs = []
    for row in table_info:
        col_name = row["name"] if isinstance(row, sqlite3.Row) else row[1]
        pk_ord = int(row["pk"] if isinstance(row, sqlite3.Row) else row[5])
        if pk_ord > 0:
            pk_pairs.append((pk_ord, col_name))
    pk_cols = [col_name for _, col_name in sorted(pk_pairs)]

    if pk_cols != ["player_id", "mode", "difficulty"]:
        with conn:
            conn.execute("DROP INDEX IF EXISTS idx_scores_rank;")
            conn.execute("DROP INDEX IF EXISTS idx_scores_rank_diff;")
            conn.execute("ALTER TABLE scores RENAME TO scores_legacy;")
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
                    PRIMARY KEY (player_id, mode, difficulty)
                );
                """
            )
            conn.execute(
                """
                INSERT OR REPLACE INTO scores (
                    player_id, mode, pilot_name, score, difficulty,
                    wave_reached, sector_reached, victory, timestamp_ms, updated_at_ms
                )
                SELECT
                    player_id,
                    mode,
                    pilot_name,
                    score,
                    CASE
                        WHEN difficulty IN ('EASY', 'NORMAL', 'HARD') THEN difficulty
                        ELSE 'NORMAL'
                    END,
                    wave_reached,
                    sector_reached,
                    victory,
                    timestamp_ms,
                    updated_at_ms
                FROM scores_legacy;
                """
            )
            conn.execute("DROP TABLE scores_legacy;")

    conn.execute(
        """
        CREATE INDEX IF NOT EXISTS idx_scores_rank
            ON scores (mode, score DESC, wave_reached DESC, timestamp_ms ASC);
        """
    )
    conn.execute(
        """
        CREATE INDEX IF NOT EXISTS idx_scores_rank_diff
            ON scores (mode, difficulty, score DESC, wave_reached DESC, timestamp_ms ASC);
        """
    )
    conn.commit()


def get_conn() -> sqlite3.Connection:
    conn = sqlite3.connect(DB_PATH, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    return conn


_conn = get_conn()
with _db_lock:
    init_db(_conn)


def query_scores_by_mode(
    mode_filter: str | None = None,
    limit: int = DEFAULT_LIMIT,
    difficulty_filter: str | None = None,
) -> dict[str, list[dict]]:
    modes = (mode_filter,) if mode_filter in VALID_MODES else VALID_MODES
    has_diff = difficulty_filter in VALID_DIFFICULTIES
    result: dict[str, list[dict]] = {}
    with _db_lock:
        for mode in modes:
            if has_diff:
                rows = _conn.execute(
                    """
                    SELECT player_id, pilot_name, score, mode, difficulty,
                           wave_reached, sector_reached, victory, timestamp_ms
                    FROM scores
                    WHERE mode = ? AND difficulty = ? AND score > 0
                    ORDER BY score DESC, wave_reached DESC, timestamp_ms ASC
                    LIMIT ?
                    """,
                    (mode, difficulty_filter, limit),
                ).fetchall()
            else:
                rows = _conn.execute(
                    """
                    SELECT player_id, pilot_name, score, mode, difficulty,
                           wave_reached, sector_reached, victory, timestamp_ms
                    FROM scores
                    WHERE mode = ? AND score > 0
                    ORDER BY score DESC, wave_reached DESC, timestamp_ms ASC
                    LIMIT ?
                    """,
                    (mode, limit),
                ).fetchall()
            result[mode] = [
                {
                    "playerId": row["player_id"],
                    "pilotName": row["pilot_name"],
                    "score": int(row["score"]),
                    "mode": row["mode"],
                    "difficulty": row["difficulty"],
                    "waveReached": int(row["wave_reached"]),
                    "sectorReached": int(row["sector_reached"]),
                    "victory": bool(row["victory"]),
                    "timestampMs": int(row["timestamp_ms"]),
                }
                for row in rows
            ]
    return result


def compute_rank_locked(player_id: str, mode: str, difficulty: str) -> int | None:
    rows = _conn.execute(
        """
        SELECT player_id
        FROM scores
        WHERE mode = ? AND difficulty = ? AND score > 0
        ORDER BY score DESC, wave_reached DESC, timestamp_ms ASC
        """,
        (mode, difficulty),
    ).fetchall()
    for idx, row in enumerate(rows, start=1):
        if row["player_id"] == player_id:
            return idx
    return None


def check_rate_limit(client_ip: str) -> bool:
    cutoff = time.monotonic() - RATE_WINDOW_SEC
    now_mono = time.monotonic()
    with _rate_lock:
        timestamps = [ts for ts in _rate_buckets.get(client_ip, []) if ts >= cutoff]
        if len(timestamps) >= RATE_MAX_WRITES:
            _rate_buckets[client_ip] = timestamps
            return False
        timestamps.append(now_mono)
        _rate_buckets[client_ip] = timestamps
        if len(_rate_buckets) > 2048:
            # Prune stale IPs occasionally to keep memory bounded
            stale = [k for k, v in _rate_buckets.items() if not v or v[-1] < cutoff]
            for k in stale:
                _rate_buckets.pop(k, None)
        return True


class LeaderboardHandler(BaseHTTPRequestHandler):
    server_version = "VoidVanguardLeaderboard/1.0"

    def log_message(self, format: str, *args) -> None:
        # Suppress noisy per-request stderr logs while keeping errors visible
        return

    def client_ip(self) -> str:
        xff = self.headers.get("X-Forwarded-For", "").strip()
        if xff:
            return xff.split(",")[0].strip()
        return self.client_address[0] if self.client_address else "unknown"

    def send_json(self, status: int, payload: dict) -> None:
        body = json.dumps(payload, separators=(",", ":")).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def read_json_body(self) -> tuple[dict | None, str | None]:
        raw_len = self.headers.get("Content-Length")
        if raw_len is None:
            return None, "Missing Content-Length"
        try:
            length = int(raw_len)
        except ValueError:
            return None, "Invalid Content-Length"
        if length <= 0 or length > MAX_BODY_BYTES:
            return None, "Request body size out of bounds"
        raw = self.rfile.read(length)
        try:
            data = json.loads(raw.decode("utf-8"))
        except Exception:
            return None, "Invalid UTF-8 JSON"
        if not isinstance(data, dict):
            return None, "JSON payload must be an object"
        return data, None

    def do_GET(self) -> None:
        parsed = urlparse(self.path)
        if parsed.path == "/api/health":
            self.send_json(200, {"ok": True, "service": "void-vanguard-leaderboard"})
            return

        if parsed.path == "/api/scores":
            qs = parse_qs(parsed.query)
            mode_arg = qs.get("mode", [None])[0]
            if mode_arg is not None and mode_arg not in VALID_MODES:
                self.send_json(400, {"ok": False, "error": "Invalid mode"})
                return
            diff_arg = qs.get("difficulty", [None])[0]
            if diff_arg is not None and diff_arg not in VALID_DIFFICULTIES:
                self.send_json(400, {"ok": False, "error": "Invalid difficulty"})
                return
            try:
                limit = int(qs.get("limit", [str(DEFAULT_LIMIT)])[0])
            except ValueError:
                limit = DEFAULT_LIMIT
            limit = max(1, min(limit, MAX_LIMIT))
            scores = query_scores_by_mode(mode_arg, limit, difficulty_filter=diff_arg)
            self.send_json(200, {"ok": True, "serverTimeMs": now_ms(), "scores": scores})
            return

        self.send_json(404, {"ok": False, "error": "Not found"})

    def do_POST(self) -> None:
        if not check_rate_limit(self.client_ip()):
            self.send_json(429, {"ok": False, "error": "Rate limit exceeded"})
            return

        parsed = urlparse(self.path)
        data, err = self.read_json_body()
        if err or data is None:
            self.send_json(400, {"ok": False, "error": err or "Bad request"})
            return

        if parsed.path == "/api/scores":
            self.handle_submit_score(data)
            return
        if parsed.path == "/api/profile/rename":
            self.handle_rename(data)
            return

        self.send_json(404, {"ok": False, "error": "Not found"})

    def handle_submit_score(self, data: dict) -> None:
        player_id = data.get("playerId")
        if not isinstance(player_id, str) or not PLAYER_ID_RE.match(player_id):
            self.send_json(400, {"ok": False, "error": "Invalid playerId"})
            return

        mode = data.get("mode")
        if mode not in VALID_MODES:
            self.send_json(400, {"ok": False, "error": "Invalid mode"})
            return

        difficulty = data.get("difficulty", "NORMAL")
        if difficulty not in VALID_DIFFICULTIES:
            self.send_json(400, {"ok": False, "error": "Invalid difficulty"})
            return

        score = data.get("score")
        wave_reached = data.get("waveReached", 1)
        sector_reached = data.get("sectorReached", 1)
        victory = bool(data.get("victory", False))
        timestamp_ms = data.get("timestampMs")

        if not isinstance(score, int) or isinstance(score, bool) or not (1 <= score <= 50_000_000):
            self.send_json(400, {"ok": False, "error": "Invalid score"})
            return
        if not isinstance(wave_reached, int) or isinstance(wave_reached, bool) or not (1 <= wave_reached <= 999):
            self.send_json(400, {"ok": False, "error": "Invalid waveReached"})
            return
        if not isinstance(sector_reached, int) or isinstance(sector_reached, bool) or not (1 <= sector_reached <= 999):
            self.send_json(400, {"ok": False, "error": "Invalid sectorReached"})
            return

        ts_ms = int(timestamp_ms) if isinstance(timestamp_ms, int) and timestamp_ms > 0 else now_ms()
        pilot_name = sanitize_pilot_name(data.get("pilotName", "ACE"))
        updated_at = now_ms()

        updated = False
        with _db_lock:
            existing = _conn.execute(
                "SELECT score, wave_reached FROM scores WHERE player_id = ? AND mode = ? AND difficulty = ?",
                (player_id, mode, difficulty),
            ).fetchone()

            if existing is None:
                _conn.execute(
                    """
                    INSERT INTO scores (
                        player_id, mode, pilot_name, score, difficulty,
                        wave_reached, sector_reached, victory, timestamp_ms, updated_at_ms
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        player_id,
                        mode,
                        pilot_name,
                        score,
                        difficulty,
                        wave_reached,
                        sector_reached,
                        1 if victory else 0,
                        ts_ms,
                        updated_at,
                    ),
                )
                updated = True
            else:
                old_score = int(existing["score"])
                old_wave = int(existing["wave_reached"])
                if score > old_score or (score == old_score and wave_reached > old_wave):
                    _conn.execute(
                        """
                        UPDATE scores
                        SET pilot_name = ?, score = ?,
                            wave_reached = ?, sector_reached = ?, victory = ?,
                            timestamp_ms = ?, updated_at_ms = ?
                        WHERE player_id = ? AND mode = ? AND difficulty = ?
                        """,
                        (
                            pilot_name,
                            score,
                            wave_reached,
                            sector_reached,
                            1 if victory else 0,
                            ts_ms,
                            updated_at,
                            player_id,
                            mode,
                            difficulty,
                        ),
                    )
                    updated = True

            # Keep pilot nickname consistent across all modes and difficulties for this player
            _conn.execute(
                "UPDATE scores SET pilot_name = ?, updated_at_ms = ? WHERE player_id = ?",
                (pilot_name, updated_at, player_id),
            )
            _conn.commit()
            rank = compute_rank_locked(player_id, mode, difficulty)

        scores = query_scores_by_mode(None, DEFAULT_LIMIT)
        self.send_json(200, {"ok": True, "updated": updated, "rank": rank, "scores": scores})

    def handle_rename(self, data: dict) -> None:
        player_id = data.get("playerId")
        if not isinstance(player_id, str) or not PLAYER_ID_RE.match(player_id):
            self.send_json(400, {"ok": False, "error": "Invalid playerId"})
            return

        pilot_name = sanitize_pilot_name(data.get("pilotName", "ACE"))
        updated_at = now_ms()
        with _db_lock:
            _conn.execute(
                "UPDATE scores SET pilot_name = ?, updated_at_ms = ? WHERE player_id = ?",
                (pilot_name, updated_at, player_id),
            )
            _conn.commit()

        scores = query_scores_by_mode(None, DEFAULT_LIMIT)
        self.send_json(200, {"ok": True, "pilotName": pilot_name, "scores": scores})


def main() -> None:
    server = ThreadingHTTPServer((HOST, PORT), LeaderboardHandler)
    print(f"Void Vanguard leaderboard listening on http://{HOST}:{PORT} (db={DB_PATH})", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
