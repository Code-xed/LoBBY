# LoBBY

**Local-first file sharing over your existing Wi-Fi network.**

LoBBY discovers nearby LoBBY devices over mDNS (`_lobby._tcp.`) and delivers a modern Compose Multiplatform sending and receiving experience alongside a built-in WebDAV browser compatibility interface. The **1.0-alpha** architecture brings a shared KMP UI (`:shared`), discovery-centered Home with **Pond Radar** and **Circuit Flash** modes, water-droplet transfer animations, pause/resume/retry chunk scheduling, Wi-Fi band capability probing, procedural Space-Bot device sigils, and customizable sounds & explicit-amplitude haptics.

LoBBY is an independent open-source project by **Code-xed**.

---

## What It Does

### Discovery & Adaptive Wi-Fi Probing
- Discovers nearby LoBBY installations on the same local network via `_lobby._tcp.` mDNS with platform identification (`plat` TXT attribute) and deterministic radar positioning.
- **Wi-Fi Capability Probing (`wcap`):** Advertises and compares each device's max supported Wi-Fi band (`2.4 GHz` / `5 GHz` / `6 GHz`) and Wi-Fi standard (`Wi-Fi 4` / `5` / `6` / `7`) plus active frequency/Mbps.
- **Optimal Link Advisor:** Alerts you on Home when both devices support `5 GHz` / `Wi-Fi 6` while connected over `2.4 GHz`, with a one-tap shortcut to Hotspot & Tethering settings.

### Secure Paired Native Transfers
- Persistent Android Keystore P-256 identity with six-digit ECDH verification-code pairing and trusted-peer management (rename, revoke, auto-accept trusted).
- End-to-end encrypted file chunks using **AES-GCM** and signed transfer-session requests.
- Parallel multi-file and multi-chunk scheduling with **Pause**, **Resume**, **Cancel**, **Retry**, and automatic transient chunk retries (up to 3 retries per chunk on brief network drops or band switches).
- Receives into temporary app-private staging files before finalizing completed transfers into your chosen shared folder (defaults to `Downloads/LobbyShare` when All Files Access is granted).
- Full **Transfer History** screen with `All` / `Received` / `Sent` filters, day grouping, open/share/delete actions, and detail sheets.
- Preserves the browser URL/QR WebDAV compatibility interface (with optional independent WebDAV serve folder & custom pluggable website folder) and direct HTTP `PUT` upload compatibility.
- Supports Android Share Sheet intake for single or multiple files.

### UI, Customization & Feedback
- **Home Radar Modes:** Switch between **Pond Radar** (animated concentric water ripples) and **Circuit Flash** (real-time FBM domain-warped dot-matrix grid, traveling signal traces, scan sweep, target reticle, sector boxes, and interactive tap bursts).
- **Circuit Flash Customizer:** Built-in customizer in Settings with 5 presets (`Signal`, `Thermal`, `Sonar`, `Circuit`, `Mono`), custom hex colors (`Signal`, `Accent`, `Background`), cell shapes (`Rect`, `Square`, `Dot`, `Diamond`), HUD toggles, and 19 fine-tuning sliders. When Circuit Flash is active, the Home screen adapts its accent palette to match your radar theme.
- **Space-Bot Device Sigils:** Deterministic dual-tone 5×5 orbital sigil avatars (`DeviceAvatarV2`) with platform badge, trusted shield, and squiggly-only wave progress rings that adapt to the sender's sigil color (receiving) or Circuit Flash theme (sending).
- **Theme, Motion & Progress:** `Light` / `Dark` / `System` themes, Android 12+ Material You dynamic colors, circular theme reveal sweep, `Full` / `Reduced` / `Off` animation modes, optional motion effect toggles, and 4 progress bar styles (`Wormy line`, `Smooth pill`, `Segmented`, `Pulse glow`).
- **Sounds & Haptics:** `SoundPool` audio engine with authored mono `.wav` clips, 5%-stepped volume preview, per-event sound toggles, and `VibrationEffect` explicit-amplitude haptics with `Light` / `Medium` / `Strong` intensity scaling.
- **Bento Settings Hub:** 9 tonal category tiles (**Appearance**, **Sounds**, **Haptics**, **Motion**, **Sharing**, **Discovery**, **Transfers**, **Storage** with `StatFs` disk usage, and **About & help** with safe UI/feedback reset).

---

## Architecture & Tech Stack

- **Modules:**
  - `:shared` (`app.localbridge.shared`) — Compose Multiplatform **1.7.3** / Kotlin **2.0.21** UI, navigation (`LobbyRoute`/`LobbyNavigator`), theme, animations, and platform contracts (`androidTarget`, `desktop` JVM, `iosX64`/`iosArm64`/`iosSimulatorArm64`).
  - `:app` (`app.localbridge`) — Android shell (AGP **8.7.3**, minSdk **26**, targetSdk **35**, Java **17**), `LocalBridgeServer` (NanoHTTPD), `NativeTransferClient`, `LobbyDiscovery`, `AndroidFeedbackManager`, `WifiCapabilityProbe`, and `ConfigBackupStore`.
  - `:desktopApp` — Desktop JVM host scaffold.
  - `WebDAV-UI/` — Browser compatibility UI served over local HTTP.

---

## Performance Target

The engineering target is a **60 MB/s median sustained native payload rate** on capable modern Wi-Fi devices. This is a target, not a guarantee — actual throughput depends on both devices, access point/hotspot band (`5 GHz` / `6 GHz` vs `2.4 GHz`), signal quality, CPU, and storage speed. LoBBY applies no artificial bandwidth cap.

---

## Use

1. Install the APK from GitHub Releases.
2. On first boot, grant storage access (defaults to `Downloads/LobbyShare`) or choose a SAF folder.
3. Tap **Turn on** on Home to start local mDNS discovery and the receiving server.
4. Select a nearby device on the radar (or use **Share** from another app to pre-fill files).
5. Pair devices on first contact by confirming the 6-digit verification code on both screens.
6. Monitor live progress, pause/resume/cancel transfers, or review past transfers in **Transfer history**.
7. Customize **Radar style**, **Circuit Flash** colors, **Theme**, **Sounds**, **Haptics**, and **Transfer performance** under **Settings**.

---

## Network & Security Notes

- The native LoBBY API uses signed device identities, authenticated sessions, and AES-GCM encrypted payload chunks. HTTP control metadata remains visible on the LAN (no TLS wrapper yet).
- Legacy browser compatibility routes (`WebDAV-UI` and direct `PUT`) remain unauthenticated and unencrypted for backwards compatibility. Use only on trusted private networks and turn off LoBBY when finished.

---

## Current Limitations & To-Do List

### Known Limitations
- **System Hotspot Auto-Switching:** Android blocks third-party apps from programmatically changing `SoftApConfiguration` (2.4 GHz ↔ 5 GHz / Wi-Fi 6) without privileged system permissions (`TETHER_PRIVILEGED` / `NETWORK_SETTINGS`). LoBBY probes hardware capabilities and provides a one-tap Hotspot settings shortcut instead.
- **Cross-Platform Client Implementations:** `:shared` compiles across Android, Desktop, and iOS targets, but full native discovery/server/transfer backends are currently implemented for **Android** only (iOS and Desktop use stub ports).
- **Process-Death Sender Resume:** Active transfer pause/resume and automatic transient chunk retries work within a live session, and receiver-side session restoration is supported, but resuming a partially sent transfer after the sender app process is force-killed is not yet persisted to disk.
- **Browser Clients:** Browser-only devices are not mDNS-discoverable and must use the local LAN URL or QR code.

### To-Do / Roadmap
- [ ] **Switchable Wi-Fi Direct Mode:** Alternative transport mode using `WifiP2pManager` (`GROUP_OWNER_BAND_5GHZ` on Android 10+) for fast direct P2P transfers without manually changing system hotspot settings or sharing an access point.
- [ ] **Optional Shizuku Hotspot Auto-Tuning:** Optional Shizuku integration for users who enable Wireless Debugging, allowing temporary hotspot band/Wi-Fi 6 optimization and automatic revert when stopping LoBBY.
- [ ] **Durable Sender Checkpoints:** Persist sender chunk bitmaps across app restarts for process-death resume.
- [ ] **Touch-to-Share / Proximity:** Implement NFC/BLE discovery hint backend behind `ProximityPort`.
- [ ] **Desktop (Windows/Linux/macOS) Backend:** Implement `LobbyDiscoveryPort`, HTTP/crypto client & server, and `FeedbackPort` for `:desktopApp`.
- [ ] **iOS Target Backend:** Implement Bonjour discovery, `FeedbackPort` (`UIKit` / `AVFoundation`), and file transfer backend in `iosMain`.
- [ ] **Custom Device Name Editing:** Allow editing the advertised `LoBBY-` mDNS device name directly in Settings → Discovery.
- [ ] **TLS / HTTPS Option:** Optional self-signed/pinned TLS transport wrapper for native control metadata and WebDAV UI.
- [ ] **Pre-Accept Thumbnails:** Optional encrypted thumbnail metadata preview for incoming image/video requests.
- [ ] **Instrumentation & Macrobenchmark:** Compose UI clock tests (`DropletController` P1–P7) and Macrobenchmark frame-timing profiles.

---

## Open-Source License

LoBBY's original source code and project documentation are licensed under the [Apache License, Version 2.0](https://www.apache.org/licenses/LICENSE-2.0). See [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE). Third-party dependencies keep their own licenses; see [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

## Project Links

- Source code: https://github.com/Code-xed/Local-Bridge
- Support: https://buymeacoffee.com/codexed
- Apache License 2.0: https://www.apache.org/licenses/LICENSE-2.0
