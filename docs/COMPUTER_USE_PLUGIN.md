# DSH Live Desktop View Plugin Guide

Aera's **Computer View** streams a live view of your host desktop, animates the remote cursor, supports pinch-to-zoom, and lets you take temporary touch and keyboard control from Android—directly alongside **Live Voice** mode.

Because DeepSeek Harness (DSH) separates the core host from desktop-automation extensions, Computer View connects to a host-side plugin exposing three authenticated HTTP routes on your DSH Web server.

> This guide documents the wire contract, plugin architecture, and security requirements so you can implement or adapt a compatible local DSH plugin for your own environment.

---

## 1. Overview

When you open **Computer view** from the chat menu (or trigger it via Live Voice / computer-use tool calls), Aera:

1. Opens a long-lived **NDJSON** screenshot stream (`GET /api/live-desktop-view/capture`) scoped to the active session.
2. Adjusts the requested `frameMs` interval dynamically based on your **Computer View refresh rate** setting (`Smooth ~6 fps`, `Balanced ~3 fps`, or `Data saver`) and whether **Live Voice**, an active computer-use tool call, or **Take over** is running.
3. Renders the desktop with an animated pointer trail when `pointer` coordinates are supplied, plus a 2-line live speech caption, tappable activity peek card, and portrait/landscape **Live** notch pill.
4. Supports optional **Take over** (`GET|POST|DELETE /api/live-desktop-view/takeover` and `POST /api/live-desktop-view/input`), which guards against concurrent agent clicks in that session while you tap or type.

---

## 2. Required HTTP Endpoints & Authentication

All three routes **must** enforce DSH session cookie authentication (`auth: 'required'`) and `Origin` validation via the active `/connect` peer session:

- Request headers sent by Aera:
  - `Cookie: <session-cookie>`
  - `Origin: <link.origin>`
- If the host returns HTTP `401` (expired/invalid session) or HTTP `404` (plugin not installed), Aera stops auto-retrying immediately and surfaces the status to the user.

### 2.1 Live Capture Stream (`GET /api/live-desktop-view/capture`)

Streams newline-delimited JSON (`Content-Type: application/x-ndjson`, UTF-8) frames until closed or `maxFrames` is reached.

**Query Parameters**

| Parameter | Type | Description |
| --- | --- | --- |
| `session` | `string` | Active DSH session ID. |
| `frameMs` | `integer` | Requested interval between frames in ms. Aera clamps requests to `>= 120` ms and chooses `160–1400` ms depending on state and preset (`Smooth`: `160`/`180`/`600`, `Balanced`: `320`/`360`/`850`, `Data saver`: `500`/`850`/`1400`). |
| `maxFrames` | `integer` | Maximum frames to stream before closing (`1..36000`; Aera defaults to `14400`). |

**Client Timeout**

- Aera applies a **12-second read timeout** per stream connection (`OkHttp`). Send the first frame promptly (typically within 3–5 s) and keep emitting frames or periodic keepalive frames well within 12 s to avoid unnecessary reconnects.

**NDJSON Event Objects (one JSON object per line, `\n`-terminated)**

1. **Frame event** (`kind = "frame"`):
   - `kind`: `"frame"`
   - `data`: Base64-encoded JPEG image bytes (non-empty)
   - `mediaType`: `"image/jpeg"` (recommended)
   - `app`: Foreground window/application label shown in the top bar (defaults to `"The whole desktop"` if omitted/blank)
   - `at`: Host epoch timestamp in milliseconds (`number`)
   - `pointer` *(optional)*: `{ "fx": <number 0..1>, "fy": <number 0..1> }` normalized against the same virtual desktop bounds as the JPEG image so Aera can animate the live cursor overlay.

2. **Error event** (`kind = "error"`):
   - `kind`: `"error"`
   - `reason`: Human-readable error description
   - `fatal`: `boolean` (`true` stops auto-reconnect and displays the error; `false` shows an inline warning and lets the stream continue or retry).

---

### 2.2 Take Over Guard (`GET | POST | DELETE /api/live-desktop-view/takeover`)

Manages per-session user Take Over state so automated computer-use tools pause cleanly while you control the desktop from your phone.

**Query Parameters**

- `session`: Active DSH session ID.

**Methods & Response**

- `GET`: Query whether Take Over is currently active for `session`.
- `POST`: Activate Take Over for `session` (empty JSON body).
- `DELETE`: Release Take Over for `session` (called when releasing manually, closing Computer View, or moving Aera to background).

All three methods return HTTP `200` with JSON:

```json
{ "active": true }
```

*(or `{ "active": false }` when inactive/released).*

---

### 2.3 Remote Input (`POST /api/live-desktop-view/input`)

Accepts a single touch, text, or key event while Take Over is active for the target session.

**Query Parameters**

- `session`: Active DSH session ID.

**Request JSON Payloads (`Content-Type: application/json`)**

| `kind` | Fields | Constraints |
| --- | --- | --- |
| `"tap"` | `fx`, `fy` (`number`) | Normalized `[0.0, 1.0]` coordinates relative to the captured desktop image. |
| `"text"` | `text` (`string`) | `1..2000` characters to type into the focused window. |
| `"key"` | `key` (`string`) | Strict lowercase allow-list only: `enter`, `backspace`, `tab`, `escape`, `delete`, `up`, `down`, `left`, `right`, `home`, `end`. |
| `"backspaces"` | `count` (`integer`) | `1..100` consecutive backspace presses. |

**Response**

Returns HTTP `200` with JSON `{ "ok": true }` on success, or an appropriate `4xx`/`5xx` HTTP status with a concise error message if rejected (for example, if Take Over is not active or a key is outside the allow-list).

---

## 3. Step-by-Step Implementation Checklist

1. **Register a local DSH plugin** that mounts `/api/live-desktop-view/capture`, `/api/live-desktop-view/takeover`, and `/api/live-desktop-view/input` with `auth: 'required'` and DSH's `Origin` validation.
2. **Implement desktop capture & cursor tracking**:
   - Capture the active virtual desktop, scale/encode to JPEG tuned for mobile bandwidth, and encode as Base64 inside `{"kind":"frame",...}`.
   - Honor `frameMs` (pacing loop) and `maxFrames` (clean stream termination), and abort capture immediately on client disconnect.
   - Read the OS cursor position, normalize `(fx, fy)` to `[0, 1]` within the captured virtual desktop rectangle, and attach `pointer` when valid.
   - Query the active foreground application title for `app`.
3. **Implement per-session Take Over locking**:
   - Store active takeover state keyed by `session` ID (and release on timeout or `DELETE`).
   - Hook into your computer-use tool execution path so new automated mouse/keyboard calls check the session takeover flag and refuse or wait while `active == true`.
4. **Implement validated input translation**:
   - Verify Take Over is active for `session` before dispatching OS input.
   - Map `fx`, `fy` from `[0, 1]` back into virtual desktop pixel coordinates for click synthesis.
   - Validate `key` against the 11-key allow-list (never pass arbitrary key-combo strings like `ctrl+alt+del`), and enforce `1..2000` for `text` and `1..100` for `backspaces`.
5. **Test locally with Aera**:
   - Before enabling the plugin, verify Aera displays `"Computer View plugin not found on this DSH host."` (`404`) without spinning in a retry loop.
   - After enabling, open **Computer view** in a session: verify the first frame renders within a few seconds, the FPS/Age footer updates, cursor movements animate smoothly, and **Take over** round-trips tap, text, key press, and automatic release on background/close.

---

## 4. Security Recommendations

- **Private network binding only:** Bind `dsh web` to a Tailscale IP or private LAN interface (`--host <tailscale-or-lan-ip>`), or place it behind an authenticated HTTPS reverse proxy. Never expose desktop capture or input endpoints directly to the public internet.
- **Strict session auth & Origin checks:** Keep `auth: 'required'` enabled on every route and reject requests whose `Origin` header does not match the paired peer origin.
- **Input allow-listing & bounds:** Enforce the `ALLOWED_KEYS` allow-list (`enter`, `backspace`, `tab`, `escape`, `delete`, `up`, `down`, `left`, `right`, `home`, `end`), reject out-of-range coordinates or negative/oversized `backspaces`/`text` payloads, and require active Take Over before synthesizing OS input.
- **Screen Privacy Lock on Android:** When viewing sensitive host desktops in public spaces, enable **Screen privacy lock** under **Settings > Connection** in Aera (`FLAG_SECURE`) to prevent Android screenshots, screen recordings, and app-switcher thumbnails.
