<img src="docs/aera-icon.png" alt="Aera" width="72" height="72" />

# Aera

Android client for DeepSeek Harness (DSH). Built with Kotlin and Jetpack Compose.

Connects directly to your own DSH Web host over any reachable HTTP/HTTPS address (tested over Tailscale). Launch links and saved hosts are encrypted with Android Keystore (AES-256-GCM).

## Features

- **Hands-free Live Voice & On-Device AI:** Continuous duplex voice mode with hardware AEC barge-in, Smart Standby, wake-word / tap-only modes, headset routing, and an optional on-device gatekeeper (Gemini Nano via AICore or local LiteRT-LM Gemma 3 1B) for local routing and concise spoken summaries
- **Computer View:** Live NDJSON host desktop streaming with animated cursor trail, pinch-to-zoom, live FPS/age readout, `Think:` effort control, portrait/landscape Live notch pill, and per-session Take Over tap/keyboard control — see [docs/COMPUTER_USE_PLUGIN.md](docs/COMPUTER_USE_PLUGIN.md) to set up a compatible host plugin
- **Rich Chat & Image Generation:** Live WebSocket streaming (`session/follow`), Markdown with inline rendered images & tap-to-zoom viewer, code blocks, image/file attachments, go-to Image Generation Model delegation with crash-safe restore, drafts, and edit-to-fork
- **Agent Visibility & Workspace Tools:** Structured tool call/diff cards with key-value & raw views, reasoning steps, token usage, approvals, user questions, workspace file browser, image/binary preview, and searchable JSONL session log viewer
- **Session Management & Automation:** Pin, archive/restore, rename, in-chat search, Markdown/JSON export, offline cache, ZIP backup/restore, jobs (`job/list|follow|kill`), and schedules (create, edit, run, delete)
- **Settings & Extensions:** Grouped/searchable Advanced Settings with recursive nested JSON form editor, direct Model Providers & API keys shortcuts, MCP servers, connectors & marketplace, skills (`SKILL.md` Markdown viewer), agent presets, and remote devices
- **Security & Reliability:** Multiple saved DSH hosts, Keystore-encrypted credentials, public cleartext `http://` block, Screen Privacy Lock (`FLAG_SECURE`), 5-minute background keep-alive grace, foreground service (`dataSync`) notifications, and share target (`ACTION_SEND`, `ACTION_SEND_MULTIPLE`)

## Install

Open [Releases](https://github.com/javkjc/aera/releases) on your Android device, expand **Assets**, and tap:

- **`aera-<version>.apk`** (signed release build, when available), or
- **`aera-<version>-debug.apk`** (for `v1.0.0`, which has no signed release yet)

Do **not** download `*-release-unsigned.apk` (Android will not install unsigned APKs). Tap the downloaded file, allow installs from unknown sources if prompted, and install. Checksums are in `SHA256SUMS.txt`.

## Requirements

- Android 8.0+ (API 26)
- Reachable DSH Web host
- To build: JDK 17+, Android SDK 35, Build-Tools 35.0.0

## Connect

1. **Same network on both devices:** Turn on Tailscale (recommended) or connect both your PC and phone to the same LAN. On the PC, run `tailscale ip -4` to get its IP.
2. **Start DSH Web bound to that IP** (wildcards like `0.0.0.0` are rejected; behind an HTTPS reverse proxy, pass `--public-url https://your-host --trusted-host your-host` instead):

   ```bash
   dsh web --host <your-tailscale-or-lan-ip>
   # or via npx:
   npx @deepseek-ai/dsh@latest web --host <your-tailscale-or-lan-ip>
   ```

3. **Pair in Aera** using either option:
   - **QR code (recommended):** In DSH Web, open **Settings > Remote connection > QR code login > Create QR code** (single-use, expires in ~2 minutes), then tap **Scan QR code** or **Upload QR screenshot** in Aera.
   - **Launch link:** Copy the tokenized URL from DSH Web (for example, `http://<tailscale-ip>:3080/?token=...` or `https://your-host/?token=...`), paste it in Aera, and tap **Connect**.

If the phone times out connecting to port `3080`, allow inbound TCP `3080` in your PC firewall for your Tailscale or private network only (do not expose it to the public internet).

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
git clone https://github.com/javkjc/aera.git
cd aera
./gradlew testDebugUnitTest
./gradlew assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease  # app/build/outputs/apk/release/app-release-unsigned.apk
```

CI runs `testDebugUnitTest` and `assembleDebug` on pushes and PRs (`.github/workflows/android.yml`).

## Contributing

Issues and PRs are welcome. Before opening a PR:

- Make sure `./gradlew testDebugUnitTest assembleDebug` passes with no warnings.
- Use `DshDesign.kt` tokens instead of hardcoded colors.
- Keep personal IPs, tokens, and private info out of code, tests, and screenshots.

## Ideas for PRs

- Home-screen widgets (Glance)
- Instrumented UI smoke tests
- Localization and accessibility pass

## License

MIT License. See [LICENSE](LICENSE).
