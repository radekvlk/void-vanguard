# Privacy Policy for Void Vanguard

Last updated: 2026-12-16

Void Vanguard (`cz.radekvlk.voidvanguard`) is an arcade space shooter game developed by Radek Vlk.

## 1. Data Stored Locally on Your Device
Void Vanguard stores your game progress, upgrades, selected visual theme, difficulty/control preferences, and local high-score entries directly on your device using Android `SharedPreferences`. You can clear local high scores at any time in the High Scores screen or by uninstalling the app.

## 2. Optional Online Leaderboard Data
If your device has internet access and you submit a score or set a pilot callsign, the app communicates over HTTPS with the Void Vanguard leaderboard service to store and display shared rankings. The following game-related data is transmitted and stored for leaderboard functionality:
- **Player ID**: An anonymous, app-generated random UUID stored locally on your device to distinguish your leaderboard entries and allow callsign updates.
- **Pilot Callsign**: An 8-character arcade nickname chosen by you (defaults to `ACE`). Please avoid entering personal real-world information in your callsign.
- **Gameplay Metrics**: Your score, game mode, difficulty level, wave/level reached, victory status, and timestamp.

## 3. Data We Do Not Collect
- Void Vanguard contains **no third-party advertising SDKs** and **no behavioral analytics or ad-tracking SDKs**.
- We do not collect location data, contacts, photos, microphone/camera data, financial information, or device hardware identifiers.
- We do not sell or share your data with third-party data brokers or advertisers.

## 4. Network Permissions & Device Features
- `INTERNET`: Used solely to fetch and submit shared leaderboard scores (and in non-Play sideload builds, to check public GitHub releases).
- `VIBRATE`: Used solely for optional in-game haptic feedback, which can be disabled in Settings.

## 5. Contact & Data Deletion Requests
Because the online leaderboard uses only an anonymous app-generated UUID and your chosen callsign, if you would like your online leaderboard entries removed or have any questions about this Privacy Policy, please open an issue on the project repository or contact the developer via the support email listed on the Google Play Store listing.
