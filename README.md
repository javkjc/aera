<p align="center">
  <img src="docs/aera-icon.png" alt="Aera icon" width="96" height="96" />
</p>

<h1 align="center">Aera</h1>

<p align="center">
  Native Android client for <strong>DeepSeek Harness (DSH)</strong> — built with Kotlin, Jetpack Compose, and Material 3.
</p>

<p align="center">
  <code>com.zeren.aera</code> · Android 8.0+ (API 26–35) · Kotlin / JVM 17
</p>

---

## Overview

**Aera** brings full DeepSeek Harness (DSH) host control to Android over your own network (LAN, Tailscale, VPN, or HTTPS). It connects directly to your DSH Web host with zero third-party cloud relay, encrypts credentials at rest in Android Keystore, and keeps active turns alive in the background with native notifications.

## Features

- **Live Streaming Chat** — real-time WebSocket streaming (`session/follow`) with Markdown rendering, syntax-formatted code blocks, image & file attachments, upload/download progress, voice input, and per-session drafts.
- **Trajectory, Approvals & Questions** — inspect tool calls, shell/patch cards, reasoning steps, and token usage; approve or reject tool intents and answer blocking user questions on the go.
- **Session & Content Management** — pin/unpin, archive/restore, rename, fork/edit sent messages, in-chat search, Markdown/JSON export, offline cached chat viewing, and full ZIP backup/restore.
- **Workspace & Session Logs** — browse host project directories, search workspace files, preview images/binaries, and inspect JSONL session logs in-app.
- **Jobs & Schedules** — monitor background jobs (`job/list|follow|kill`) and create, edit, run, or delete recurring schedules.
- **Settings & Host Extensions** — schema-driven friendly editors across DSH namespaces (with raw JSON toggle), Plugins manager, Agent Presets viewer, MCP Servers (watch/probe/restart), Connectors & Marketplace, Skills viewer, and Remote & devices status.
- **Multi-Host Switching** — save multiple DSH hosts encrypted on-device and switch between them from **Settings → Connection**.
- **Background Turns & Notifications** — foreground `dataSync` service keeps streaming turns alive when backgrounded, with separate priority channels for **Turn completed** and **Approvals & questions** plus tap-to-open session deep-links.
- **Android Share Target** — share text from any Android app directly into an Aera chat draft.
- **Security by Default** — Android Keystore AES-256-GCM encryption for saved launch links and host profiles, system CA trust, public cleartext `http://` warnings, R8 release minification, and redacted local crash diagnostics.

---

## Screenshots

> Clean screenshots of the `com.zeren.aera` build (using a sanitized demo host) can be placed in `docs/screenshots/` and linked below before publishing a public release:
> - `docs/screenshots/chats.png` — Chats list & navigation drawer (Dark / Light)
> - `docs/screenshots/chat.png` — Live streaming chat, tool cards & model picker
> - `docs/screenshots/settings.png` — Grouped Settings hub & host extensions
> - `docs/screenshots/jobs.png` — Jobs & Schedules monitor

---

## Requirements

- **Android device:** Android 8.0+ (API 26 or higher)
- **DSH Web host:** Reachable over LAN, [Tailscale](https://tailscale.com), another private VPN, or an HTTPS reverse proxy
- **To build from source:** JDK 17+, Android SDK Platform 35, Build-Tools 35.0.0

---

## Quickstart (Connect to Your DSH Host)

### Option A — Launch Link
1. On your DSH Web host, copy the launch link (`https://your-host/?token=…` or `http://<tailscale-ip>:<port>/?token=…`).
2. Open **Aera** on your phone.
3. Paste the launch link and tap **Connect**.

### Option B — QR Code Screenshot
1. In **DSH Web**, open **Settings → Remote connection → QR code login → Create QR code**.
2. Take a screenshot of the QR code (single-use; expires in ~2 minutes).
3. In **Aera**, tap **Upload QR screenshot** and pick the screenshot.

### Network & Security Notes
- **Tailscale / LAN:** Private RFC1918 (`10.x`, `172.16–31.x`, `192.168.x`), loopback, `.local`, `.ts.net`, and Tailscale CGNAT (`100.64.0.0/10`) hosts work over `http://` or `https://`.
- **Public Internet:** Always place your DSH host behind **HTTPS** (e.g. Cloudflare Tunnel, Caddy, or Nginx). Aera flags public cleartext `http://` endpoints in Onboarding and Settings.
- **Multi-Host:** Connecting to another DSH host automatically saves it to **Settings → Connection → Saved hosts** (encrypted via Android Keystore) for quick switching.

---

## Build & Test

### Run JVM Unit Tests
```bash
./gradlew testDebugUnitTest
```

### Build Debug APK
```bash
./gradlew assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

### Build Release APK (R8 Minified)
```bash
./gradlew assembleRelease
```
Output: `app/build/outputs/apk/release/app-release-unsigned.apk`

> **Release signing:** Keep your `.jks` / `.keystore` and passwords out of git (already ignored by `.gitignore`). Configure a local `signingConfigs` block or CI secrets when publishing signed GitHub Releases.

---

## Project Structure

```text
app/src/main/java/com/zeren/aera/
├── MainActivity.kt             # App shell, navigation drawer, routing, intents
├── Notifications.kt            # Notification channels & session deep-links
├── TurnForegroundService.kt    # Foreground service for active background turns
├── AppDiagnostics.kt           # Local redacted crash diagnostics
├── data/                       # DSH RPC/WebSocket client, Keystore cipher, storage
└── ui/
    ├── DshDesign.kt            # Cobalt Blue & Deep Slate-Ink theme tokens
    ├── components/             # Shared UI chrome & update banner
    ├── dialogs/                # Pickers, approvals, questions, search, schedules
    ├── screens/                # Onboarding, Chats, Chat, Jobs, Settings, Storage
    └── sheets/                 # Session info, Trajectory, Agents, Usage
```

## CI

GitHub Actions (`.github/workflows/android.yml`) runs `./gradlew --no-daemon testDebugUnitTest assembleDebug` on pushes and pull requests and uploads `aera-debug` as a build artifact.
