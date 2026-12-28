<img src="docs/aera-icon.png" alt="Aera" width="72" height="72" />

# Aera

Android client for [DeepSeek Harness](https://github.com/deepseek-ai) (DSH), built with Kotlin and Jetpack Compose.

Connects directly to your own DSH Web host over Tailscale, LAN, or HTTPS. Launch links and saved host credentials are encrypted on-device with Android Keystore (`AES-256-GCM`).

## Features

- **Hands-free Live Voice & On-Device AI:** Continuous duplex voice mode with hardware AEC barge-in, Smart Standby, wake-word / tap-only modes, headset routing, and an optional on-device gatekeeper (Gemini Nano via AICore or local LiteRT-LM Gemma 3 1B) for local routing and concise spoken summaries.
- **Computer View:** Live NDJSON host desktop streaming with an animated cursor trail, pinch-to-zoom, live FPS/age readout, `Think:` effort control, portrait/landscape Live notch pill, and per-session **Take over** tap/keyboard control. See [docs/COMPUTER_USE_PLUGIN.md](docs/COMPUTER_USE_PLUGIN.md) to build a compatible host plugin.
- **Rich Chat & Image Generation:** Live WebSocket streaming (`session/follow`), Markdown with inline images & tap-to-zoom viewer, code blocks, image/file attachments, go-to Image Generation Model delegation with crash-safe restore, drafts, and edit-to-fork.
- **Agent Visibility & Workspace Tools:** Structured tool call/diff cards with key-value & raw JSON views, reasoning steps, token usage, approvals, user questions, workspace file browser, image/binary preview, and searchable JSONL session log viewer.
- **Session Management & Automation:** Pin, archive/restore, rename, in-chat search, Markdown/JSON export, offline cache, ZIP backup/restore, jobs (`job/list|follow|kill`), and schedules (create, edit, run, delete).
- **Settings & Extensions:** Grouped, searchable Advanced Settings with a recursive nested JSON form editor, direct Model Providers & API keys shortcuts, MCP servers, connectors & marketplace, skills (`SKILL.md` Markdown viewer), agent presets, and remote devices.
- **Security & Reliability:** Multiple saved DSH hosts, Keystore-encrypted credentials, hard-blocked public cleartext `http://`, **Screen privacy lock** (`FLAG_SECURE`), 5-minute background keep-alive grace window, foreground service (`dataSync`) notifications, and Android share target (`ACTION_SEND`, `ACTION_SEND_MULTIPLE`).

## Install

Open [Releases](https://github.com/javkjc/aera/releases) on your Android device, expand **Assets**, and tap:

- **`aera-<version>.apk`** — signed release APK (`v1.5.0+`, recommended).
- **`aera-<version>-debug.apk`** — only for older pre-signing releases (`v1.0.0`–`v1.4.0`).

Do **not** download `*-release-unsigned.apk` (Android will not install unsigned APKs). Checksums are in `SHA256SUMS.txt`.

> **Note:** If you previously installed a debug APK or an APK signed with a different keystore, uninstall it once before installing the signed release APK.

## Requirements

- Android 8.0+ (API 26), `arm64-v8a` for optional local LiteRT-LM models
- Reachable DSH Web host
- To build: JDK 17+, Android SDK 35, Build-Tools 35.0.0

## Connect

1. **Same network on both devices:** Turn on Tailscale (recommended) or connect your PC and phone to the same LAN. On the PC, run `tailscale ip -4` to get its IP.
2. **Start DSH Web bound to that IP** (wildcards like `0.0.0.0` are rejected; behind an HTTPS reverse proxy, pass `--public-url https://your-host --trusted-host your-host` instead):

   ```bash
   dsh web --host <your-tailscale-or-lan-ip>
   # or via npx:
   npx @deepseek-ai/dsh@latest web --host <your-tailscale-or-lan-ip>
   ```

3. **Pair in Aera:**
   - **QR code (recommended):** In DSH Web, open **Settings > Remote connection > QR code login > Create QR code** (single-use, expires in ~2 minutes), then tap **Scan QR code** or **Upload QR screenshot** in Aera.
   - **Launch link:** Copy the tokenized URL from DSH Web (for example, `http://<tailscale-ip>:3080/?token=...` or `https://your-host/?token=...`), paste it in Aera, and tap **Connect**.

If the phone times out connecting to port `3080`, allow inbound TCP `3080` in your PC firewall for your Tailscale or private network only (never expose it to the public internet).

Cleartext `http://` is permitted only for loopback, RFC1918 LAN, `.local`, `.ts.net`, and `100.64.0.0/10` (Tailscale). Public hosts must use `https://`.

## Documentation

- [DSH Live Desktop View Plugin Guide](docs/COMPUTER_USE_PLUGIN.md) — wire contract, setup checklist, and security recommendations for enabling Computer View.

## Screenshots & Demos

> Updated screenshots and screen recordings for **Live Voice**, **Computer View**, and the new **Settings** UI are coming soon.

1. Start from DSH Web, open **Settings > Remote connection**, and generate a QR code (address and QR masked):

   | DSH Web | Remote connection | QR login |
   | :---: | :---: | :---: |
   | <img src="docs/screenshots/01-dsh-home.jpg" alt="DSH Web home" width="260" /> | <img src="docs/screenshots/02-dsh-remote-connection.jpg" alt="Remote connection" width="260" /> | <img src="docs/screenshots/03-dsh-qr-code.jpg" alt="QR login" width="260" /> |

2. Open Aera, scan or upload the QR code, and start chatting:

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
./gradlew assembleRelease  # signed when signing.properties or env vars are set
```

GitHub Actions runs `testDebugUnitTest` and `assembleDebug` on pushes and PRs, and publishes signed release APKs with `SHA256SUMS.txt` on `v*` tags (`.github/workflows/android.yml`).

## Contributing

Issues and PRs are welcome. Before opening a PR:

- Ensure `./gradlew testDebugUnitTest assembleDebug` passes with zero warnings.
- Use `DshDesign.kt` tokens instead of hardcoded colors.
- Keep personal IPs, tokens, keystores, and private info out of code, tests, and screenshots.

## License

MIT License. See [LICENSE](LICENSE).
