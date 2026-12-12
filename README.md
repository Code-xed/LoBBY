<div align="center">

<img src="docs/assets/lobby-banner.svg" alt="LoBBY Brand Banner" width="100%" />

<br />

<h3>Local-first encrypted Wi-Fi file sharing built with Compose Multiplatform</h3>

<p>
  <a href="https://github.com/Code-xed/LoBBY/releases">
    <img src="https://img.shields.io/github/v/release/Code-xed/LoBBY?include_prereleases&style=for-the-badge&color=25C7B2&labelColor=0B1119&label=Release" alt="Latest Release" />
  </a>
  <a href="https://github.com/Code-xed/LoBBY/actions/workflows/android-build.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/Code-xed/LoBBY/android-build.yml?style=for-the-badge&labelColor=0B1119&label=CI%20Build" alt="Android CI" />
  </a>
  <a href="https://github.com/Code-xed/LoBBY/actions/workflows/desktop.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/Code-xed/LoBBY/desktop.yml?style=for-the-badge&labelColor=0B1119&label=Desktop%20CI" alt="Desktop CI" />
  </a>
  <a href="https://github.com/Code-xed/LoBBY/releases">
    <img src="https://img.shields.io/github/downloads/Code-xed/LoBBY/total?style=for-the-badge&color=6B8BFF&labelColor=0B1119&label=Downloads" alt="Downloads" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/github/license/Code-xed/LoBBY?style=for-the-badge&color=48D69B&labelColor=0B1119" alt="License" />
  </a>
</p>

<p>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026–35)-3DDC84?style=flat-square&logo=android&logoColor=white&labelColor=121621" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Package-com.codexed.lobby-25C7B2?style=flat-square&labelColor=121621" alt="Package ID" />
  <img src="https://img.shields.io/github/repo-size/Code-xed/LoBBY?style=flat-square&color=6B8BFF&labelColor=121621&label=Repo%20Size" alt="Repo Size" />
  <img src="https://img.shields.io/github/last-commit/Code-xed/LoBBY?style=flat-square&color=A3E8B8&labelColor=121621" alt="Last Commit" />
</p>

</div>

---

LoBBY discovers nearby LoBBY devices over local mDNS (`_lobby._tcp.`) and delivers a **Material Frosted Glass** Compose Multiplatform transfer experience alongside a bundled **WebDAV** browser interface—no accounts, no internet required, no cloud relays.

## Preview

<div align="center">
  <table>
    <tr>
      <td align="center"><img src="docs/assets/lobby-screenshot.jpg" width="175" alt="LoBBY Home" /></td>
      <td align="center"><img src="docs/assets/lobby-screenshot-1.jpg" width="175" alt="LoBBY Preview 1" /></td>
      <td align="center"><img src="docs/assets/lobby-screenshot-2.jpg" width="175" alt="LoBBY Preview 2" /></td>
      <td align="center"><img src="docs/assets/lobby-screenshot-3.jpg" width="175" alt="LoBBY Preview 3" /></td>
      <td align="center"><img src="docs/assets/lobby-screenshot-4.jpg" width="175" alt="LoBBY Preview 4" /></td>
    </tr>
  </table>
</div>

---

## Tech Stack

<div align="center">

![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Compose Multiplatform](https://img.shields.io/badge/Compose%20Multiplatform-1.7.3-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Material 3](https://img.shields.io/badge/Material%203-Frosted%20Glass-25C7B2?style=for-the-badge&logo=materialdesign&logoColor=white)
![Android Gradle Plugin](https://img.shields.io/badge/AGP-8.7.3-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![React](https://img.shields.io/badge/React-18.3.1-61DAFB?style=for-the-badge&logo=react&logoColor=black)
![TypeScript](https://img.shields.io/badge/TypeScript-5.6.3-3178C6?style=for-the-badge&logo=typescript&logoColor=white)
![Tailwind CSS](https://img.shields.io/badge/Tailwind%20CSS-3.4.17-06B6D4?style=for-the-badge&logo=tailwindcss&logoColor=white)
![Vite](https://img.shields.io/badge/Vite-5.4.11-646CFF?style=for-the-badge&logo=vite&logoColor=white)

</div>

| Layer | Technologies Used |
|---|---|
| **Shared UI (`:shared`)** | Compose Multiplatform `1.7.3`, Kotlin `2.0.21` (`androidTarget`, `desktop` JVM, `iosX64` / `iosArm64` / `iosSimulatorArm64`), Phosphor Icons `1.0.0`, dynamic design tokens (W3C DTCG + TailwindThemeMaker CSS/JSON) |
| **Android Shell (`:app`)** | `com.codexed.lobby` (`com.codexed.lobby.debug` for side-by-side debug CI builds), minSdk `26`, targetSdk `35`, Java `17`, Android Keystore P-256 ECDH + AES-GCM, NSD/mDNS (`_lobby._tcp.`), NanoHTTPD `2.3.1`, ZXing `3.5.3`, `SoundPool`, `VibrationEffect` (`VIBRATE` + `VibrationAttributes`) |
| **Desktop (`:desktopApp`)** | Compose Desktop JVM client with mDNS discovery, pairing, encrypted transfers, transfer history, Windows MSI, and Linux DEB/RPM packaging |
| **Browser Interface (`WebDAV-UI/`)** | React `18.3.1`, TypeScript `5.6.3`, Tailwind CSS `3.4.17`, Vite `5.4.11`, Lucide icons `0.460.0` |
| **CI / Delivery** | GitHub Actions (`android-build.yml` and `release.yml` for signed APKs and complete combined releases; `desktop.yml` for desktop tests plus Windows/Linux packages, with branch CI skipping platforms whose code did not change; `branch-ci.yml` for Android unit tests & side-by-side `debug` APKs on dev branches) |

---

## Key Capabilities

### Discovery & Adaptive Wi-Fi Probing
- **mDNS Radar Discovery:** Automatically discovers nearby LoBBY devices over `_lobby._tcp.` with open-source Phosphor device-type badges (`Android`, `iOS`, `Tablet`, `Windows`, `Linux`, `macOS`) and deterministic peer placement.
- **My Profile:** Customize your display name and avatar preset (space-bot sigil or Phosphor icon avatars) shown on the radar and advertised to nearby devices.
- **Wi-Fi Capability Probing (`wcap`):** Compares supported bands (`2.4 GHz` / `5 GHz` / `6 GHz`), Wi-Fi standards (`Wi-Fi 4`–`7`), and current link throughput.
- **Optimal Link Advisor:** Surfaces a quick card when both devices support `5 GHz` / `Wi-Fi 6` on a `2.4 GHz` connection, with one-tap Hotspot settings access.

### Secure Paired Native Transfers
- **Device Pairing & Trust:** Persistent Android Keystore P-256 identity with 6-digit ECDH verification-code confirmation and trusted-device management.
- **Encrypted Parallel Transfers:** Signed session metadata and **AES-GCM** encrypted chunks across parallel multi-file workers with **Pause**, **Resume**, **Cancel**, **Retry**, silent heads-up request/progress notifications, and a quiet status-bar indicator while discoverable.
- **Queue & Incoming Card:** Interactive `FilePreviewStack`, live thumbnails across the queue preview and `Manage queued files` sheet, and a tabbed `IncomingTransferCard` with bounded scrolling and per-file open/share/delete actions for completed items.
- **Unified History & Browser Mode:** Home `Recent transfers` strip (up to 4 entries + `View all` into dedicated `Transfer history` with filters and `LobbySheet` details), plus built-in local URL + QR code fallback with an offline-bundled React web interface (`WebDAV-UI/`), custom WebDAV serve folder option, pluggable website folder, and Android Share Sheet intake.

### Theme Engine, Radars & Expressive UI
- **First-Launch Guide:** Skippable onboarding slide flow introducing storage, notifications, and nearby Wi-Fi permissions after the splash animation finishes.
- **Expressive Bento Settings:** Saturated HSL category tiles with distinct polygon/flower contours, unified `Sounds & haptics` settings, compact category heroes with integrated `Back` pills, live app version display in About, and **Developer Options** gating for the **Brand & Asset Studio** and **UI Testing Lab**.
- **Material Frosted Glass & Theme Presets:** Built-in **Material 3**, **Apple Liquid Glass**, and **Fluent UI**, plus runtime **W3C Design Tokens JSON** and **TailwindThemeMaker CSS/JSON** preset/bundle import & export.
- **Home Radar Modes & Customizer:** Switch between **Pond Radar** (animated water ripples) and **Circuit Flash** (real-time FBM domain-warped dot-matrix grid with 5 presets, Dark/Light auto-adapting background counterparts with manual per-mode override, tap bursts, and modal customizer sheet).
- **Space-Bot Sigils & Audio-Tactile Polish:** Deterministic 5×5 orbital sigil avatars (`DeviceAvatarV2`) with accent-adaptive colors and squiggly progress rings, authored `.wav` cues (`SoundPool`), explicit-amplitude haptic waveforms (`VibrationEffect`), circular theme reveal animations, and switchable launcher icons.

---

## Use

1. Install the latest APK from [GitHub Releases](https://github.com/Code-xed/LoBBY/releases).
2. Grant storage access (defaults to `Downloads/LobbyShare`) or choose a SAF folder.
3. Tap the power icon inside the Home radar to start discovery and receiving.
4. Pick a nearby device (or share files directly to **LoBBY** from another Android app).
5. Confirm the 6-digit verification code on first contact, then send or monitor live progress.
6. Toggle **WebDAV & Browser access** whenever the receiving device doesn't have LoBBY installed.

### Desktop

1. Install the Windows MSI or the Linux DEB/RPM from [GitHub Releases](https://github.com/Code-xed/LoBBY/releases).
2. Launch LoBBY and allow it through your firewall on private or local networks if prompted.
3. Start discovery on the **Devices** screen; the receiver listens on port `8765`.
4. Pick a nearby device, confirm the 6-digit code, and send.

---

## Performance Target & Security Notes

- **Target throughput:** `60 MB/s` median sustained native payload rate on capable `5 GHz` / `6 GHz` Wi-Fi devices (no artificial bandwidth cap; actual speeds depend on link band, storage, and hardware).
- **Native transfer security:** Signed device identities, authenticated sessions, and AES-GCM encrypted payload chunks (`HTTP` control metadata has no TLS wrapper yet).
- **Browser compatibility notice:** Legacy `WebDAV-UI` and direct HTTP `PUT` routes are unauthenticated and unencrypted for compatibility — use only on trusted private networks and turn off WebDAV/LoBBY when done.

<details>
<summary><strong>Known Limitations & Roadmap</strong></summary>

### Known Limitations
- **System Hotspot Auto-Switching:** Third-party Android apps cannot programmatically switch `SoftApConfiguration` (`2.4 GHz` ↔ `5 GHz` / `Wi-Fi 6`) without privileged system permissions; LoBBY detects mismatches and links directly to Hotspot settings.
- **Platform Backends:** `:shared` compiles for Android, Desktop JVM, and iOS. Native discovery, pairing, and encrypted transfer backends are implemented for **Android, Windows, and Linux**; iOS still uses stub ports.
- **Process-Death Sender Resume:** Live pause/resume, transient retries, and receiver-side session restoration work, while durable sender resume across full app process kills is not yet persisted.
- **Browser Clients:** Browser-only devices aren't mDNS-discoverable and connect via local URL / QR code.

### Roadmap
- [ ] Switchable **Wi-Fi Direct (`5 GHz`)** direct P2P transfer mode (`WifiP2pManager`)
- [ ] Optional **Shizuku** hotspot band auto-tuning
- [ ] Durable sender chunk checkpoints across process restarts
- [ ] macOS desktop packaging and iOS discovery/transfer backends
- [ ] Custom advertised mDNS device name editing & optional TLS/HTTPS wrapper
- [ ] Encrypted pre-accept image/video thumbnails & Compose macrobenchmark profiles

</details>

---

## Documentation

- [`docs/NETWORK_ARCHITECTURE.md`](docs/NETWORK_ARCHITECTURE.md) — Discovery, pairing, encrypted chunk transfer protocol, and platform notes
- [`WebDAV-UI/README.md`](WebDAV-UI/README.md) — Browser WebDAV frontend build & interface workflow
- [`CHANGELOG.md`](CHANGELOG.md) — Historical milestone summary (GitHub Release notes are generated per platform from commit history by [`release_notes.py`](.github/scripts/release_notes.py))

---

## License & Links

LoBBY's original source code and documentation are licensed under the [**Apache License 2.0**](https://www.apache.org/licenses/LICENSE-2.0) — see [`LICENSE`](LICENSE), [`NOTICE`](NOTICE), and [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

- **Source code:** https://github.com/Code-xed/LoBBY
- **Support:** https://buymeacoffee.com/codexed
