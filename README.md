<img src="docs/aera-icon.png" alt="Aera" width="72" height="72" />

# Aera

Android client for DeepSeek Harness (DSH). Built with Kotlin and Jetpack Compose.

Connects directly to your own DSH Web host over LAN, Tailscale, VPN, or HTTPS. Launch links and saved hosts are encrypted with Android Keystore (AES-256-GCM).

## Features

- Live WebSocket streaming (`session/follow`), Markdown, code blocks, image/file attachments, voice input, drafts, edit-to-fork
- Tool call/diff cards, reasoning steps, token usage, approvals, and user questions
- Pin, archive/restore, rename, in-chat search, Markdown/JSON export, offline cache, ZIP backup/restore
- Workspace file browser, search, image/binary preview, and JSONL session log viewer
- Jobs (`job/list|follow|kill`) and schedules (create, edit, run, delete)
- DSH settings editor (generated forms + raw JSON), plugins, agent presets, MCP servers, connectors, skills, remote devices
- Multiple saved DSH hosts with switching in Settings > Connection
- Background foreground service (`dataSync`) with turn-completion and approval notifications
- Text share target (`ACTION_SEND`)

## Install

Download the APK from the [Releases](https://github.com/javkjc/aera/releases) page on your Android device and install it. Verify with `SHA256SUMS.txt` if needed.

## Requirements

- Android 8.0+ (API 26)
- Reachable DSH Web host
- To build: JDK 17+, Android SDK 35, Build-Tools 35.0.0

## Connect

**Launch link**
1. Copy the launch link from DSH Web (`https://your-host/?token=...`).
2. Paste it in Aera and tap **Connect**.

**QR screenshot**
1. In DSH Web, go to **Settings > Remote connection > QR code login > Create QR code**.
2. Screenshot it (single-use, expires in ~2 minutes).
3. In Aera, tap **Upload QR screenshot** and pick it.

If DSH Web shows `http://127.0.0.1:3080/?token=...` and hides QR login, restart it bound to your Tailscale or LAN IP (one concrete IPv4/IPv6; wildcards like `0.0.0.0` are rejected):

```bash
dsh web --host <your-tailscale-or-lan-ip>
# or via npx:
npx @deepseek-ai/dsh@latest web --host <your-tailscale-or-lan-ip>
```

Behind an HTTPS reverse proxy, pass `--public-url https://your-host --trusted-host your-host`.

HTTP is allowed for loopback, RFC1918 LAN, `.local`, `.ts.net`, and `100.64.0.0/10` (Tailscale). Use HTTPS for public hosts.

## Screenshots

1. Start from DSH Web, open **Settings > Remote connection**, and generate a QR code (address and QR masked here):

   | DSH Web | Remote connection | QR login |
   | :---: | :---: | :---: |
   | <img src="docs/screenshots/01-dsh-home.jpg" alt="DSH Web home" width="260" /> | <img src="docs/screenshots/02-dsh-remote-connection.jpg" alt="Remote connection" width="260" /> | <img src="docs/screenshots/03-dsh-qr-code.jpg" alt="QR login" width="260" /> |

2. Open Aera, upload the QR screenshot, and start chatting:

   | Onboarding | Connected drawer | Chat |
   | :---: | :---: | :---: |
   | <img src="docs/screenshots/04-aera-onboarding.jpg" alt="Aera onboarding" width="220" /> | <img src="docs/screenshots/05-aera-drawer.jpg" alt="Aera drawer" width="220" /> | <img src="docs/screenshots/06-aera-chat.jpg" alt="Aera chat" width="220" /> |

3. Same session synced live on DSH Web:

   <img src="docs/screenshots/07-dsh-chat-synced.jpg" alt="DSH Web synced chat" width="600" />

4. Settings and saved host management:

   | Settings | Connection |
   | :---: | :---: |
   | <img src="docs/screenshots/08-aera-settings.jpg" alt="Aera settings" width="220" /> | <img src="docs/screenshots/09-aera-connection.jpg" alt="Aera connection" width="220" /> |

## Build

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease  # app/build/outputs/apk/release/app-release-unsigned.apk
```

CI runs `testDebugUnitTest` and `assembleDebug` on pushes and PRs (`.github/workflows/android.yml`).
