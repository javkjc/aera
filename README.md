<p align="center">
  <img src="docs/aera-icon.png" alt="Aera" width="88" height="88" />
</p>

<h1 align="center">Aera</h1>

<p align="center">
  Android client for DeepSeek Harness (DSH). Built with Kotlin, Jetpack Compose, and Material 3.
</p>

## What it does

Aera connects directly to a reachable DSH Web host over LAN, Tailscale, VPN, or HTTPS. There is no cloud relay. Saved credentials are encrypted on-device with Android Keystore (AES-256-GCM).

### Key capabilities

- **Chat & streaming**: Live WebSocket streaming (`session/follow`), Markdown and code blocks, image/file uploads with progress, voice input, per-session drafts, and edit-to-fork.
- **Approvals & trajectory**: Inspect tool calls, shell/patch cards, reasoning steps, and token usage. Approve or reject tool requests and answer blocking prompts.
- **Sessions & backups**: Pin, archive/restore, rename, in-chat search, Markdown/JSON export, offline cached viewing, and ZIP backup/restore.
- **Workspace & logs**: Browse project directories, search workspace files, preview images/binaries, and view JSONL session logs.
- **Jobs & schedules**: Watch or stop background jobs (`job/list|follow|kill`) and create, edit, run, or delete schedules.
- **Settings & extensions**: Friendly editors for DSH settings namespaces (plus raw JSON mode), Plugins, Agent Presets, MCP Servers, Connectors & Marketplace, Skills, and Remote & devices.
- **Multi-host**: Save multiple DSH hosts and switch between them in **Settings > Connection**.
- **Background turns & notifications**: Foreground `dataSync` service keeps active turns connected while backgrounded, with separate channels for turn completion and approvals/questions.
- **Share target**: Share plain text from other Android apps directly into a chat draft.

## Screenshots

Place sanitized screenshots in `docs/screenshots/` and link them here before publishing a release.

## Requirements

- Android 8.0+ (API 26+)
- A reachable DSH Web host (LAN, Tailscale, VPN, or HTTPS)
- To build from source: JDK 17+, Android SDK 35, Build-Tools 35.0.0

## Connecting to a DSH host

### Launch link
1. Copy the launch link from your DSH Web host (`https://your-host/?token=...` or `http://<tailscale-ip>:<port>/?token=...`).
2. Open Aera, paste the link, and tap **Connect**.

### QR screenshot
1. In DSH Web, open **Settings > Remote connection > QR code login > Create QR code**.
2. Take a screenshot of the QR code (single-use, expires in ~2 minutes).
3. In Aera, tap **Upload QR screenshot** and select the image.

### Network notes
- Loopback, RFC1918 LAN (`10.x`, `172.16-31.x`, `192.168.x`), `.local`, `.ts.net`, and Tailscale CGNAT (`100.64.0.0/10`) hosts work over `http://` or `https://`.
- For public internet hosts, put DSH behind HTTPS (for example, Cloudflare Tunnel, Caddy, or Nginx). Aera warns on public cleartext `http://` URLs.

## Build and test

```bash
# Unit tests
./gradlew testDebugUnitTest

# Debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleDebug

# R8-minified release APK -> app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew assembleRelease
```

Keep release keystores (`*.jks`, `*.keystore`) and passwords out of git.

## Layout

```text
app/src/main/java/com/zeren/aera/
├── MainActivity.kt             # App shell, navigation drawer, routing, intents
├── Notifications.kt            # Notification channels and session deep-links
├── TurnForegroundService.kt    # Foreground service for active background turns
├── AppDiagnostics.kt           # Local redacted crash log
├── data/                       # DSH RPC/WebSocket client, Keystore cipher, storage
└── ui/
    ├── DshDesign.kt            # Theme palette and typography tokens
    ├── components/             # Shared UI controls and update banner
    ├── dialogs/                # Pickers, approvals, questions, search, schedules
    ├── screens/                # Onboarding, Chats, Chat, Jobs, Settings, Storage
    └── sheets/                 # Session info, Trajectory, Agents, Usage
```

## CI

`.github/workflows/android.yml` runs `./gradlew --no-daemon testDebugUnitTest assembleDebug` on pushes and pull requests and uploads `aera-debug`.
