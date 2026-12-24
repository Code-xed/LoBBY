<div align="center">

<img src="docs/assets/lobby-banner.svg" alt="LoBBY — local-first encrypted file sharing for Android, Windows, and Linux" width="100%" />

<br />

<h1>LoBBY — Encrypted Local File Sharing for Android, Windows &amp; Linux</h1>

<p><strong>Send files directly between Android, Windows, and Linux devices over your local Wi-Fi or LAN — peer-to-peer, encrypted, free, and open source. No accounts, no cloud relays, and no internet connection required.</strong></p>

<p>
  <a href="https://github.com/Code-xed/LoBBY/releases">
    <img src="https://img.shields.io/github/v/release/Code-xed/LoBBY?include_prereleases&style=for-the-badge&color=25C7B2&labelColor=0B1119&label=Release" alt="Latest LoBBY release" />
  </a>
  <a href="https://github.com/Code-xed/LoBBY/releases">
    <img src="https://img.shields.io/github/downloads/Code-xed/LoBBY/total?style=for-the-badge&color=6B8BFF&labelColor=0B1119&label=Downloads" alt="LoBBY downloads" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/github/license/Code-xed/LoBBY?style=for-the-badge&color=48D69B&labelColor=0B1119" alt="Apache-2.0 license" />
  </a>
  <a href="https://github.com/Code-xed/LoBBY/actions/workflows/desktop.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/Code-xed/LoBBY/desktop.yml?style=for-the-badge&labelColor=0B1119&label=Desktop%20CI" alt="LoBBY Windows and Linux desktop CI" />
  </a>
  <a href="https://github.com/Code-xed/LoBBY/actions/workflows/branch-ci.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/Code-xed/LoBBY/branch-ci.yml?style=for-the-badge&labelColor=0B1119&label=Android%20CI" alt="LoBBY Android CI" />
  </a>
</p>

<p>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white&labelColor=121621" alt="Android 8.0 and newer" />
  <img src="https://img.shields.io/badge/Windows-10%20%2F%2011%20x64-0078D4?style=flat-square&logo=windows&logoColor=white&labelColor=121621" alt="Windows 10 and 11 64-bit MSI" />
  <img src="https://img.shields.io/badge/Linux-DEB%20%2F%20RPM%20x64-FCC624?style=flat-square&logo=linux&logoColor=black&labelColor=121621" alt="Linux 64-bit DEB and RPM packages" />
  <img src="https://img.shields.io/badge/Compose%20Multiplatform-Android%20%2B%20Desktop-4285F4?style=flat-square&labelColor=121621" alt="Built with Kotlin and Compose Multiplatform" />
</p>

<p><strong><a href="https://code-xed.github.io/LoBBY/">Website</a> · <a href="https://github.com/Code-xed/LoBBY/releases/latest">Download</a> · <a href="docs/NETWORK_ARCHITECTURE.md">Architecture</a> · <a href="CHANGELOG.md">Changelog</a></strong></p>

</div>

---

**LoBBY** is a free, open-source, local-first file sharing app for **Android, Windows, and Linux**. It is built for fast, private transfers between phones, tablets, and computers on the same Wi-Fi or LAN: nearby devices discover each other over mDNS (`_lobby._tcp.`), pair once with a 6-digit verification code, and send files directly using paired, authenticated sessions with AES-GCM-encrypted payloads. There are no accounts, no cloud relays, and no internet connection required.

**Android, Windows, and Linux are first-class peers.** Every native client can send and receive, and any mix of platforms can transfer to one another. LoBBY also includes a bundled **WebDAV and browser interface** on Android and desktop so other devices on the same network can browse, upload, and download files without installing the app. The clients are built with **Kotlin and Compose Multiplatform**, sharing their protocol, state, and UI layer.

## Platforms & Downloads

| Platform | Requirements | Package |
|---|---|---|
| **Android** | Android 8.0+ (API 26+) | Signed APK (`com.codexed.lobby`) |
| **Windows** | Windows 10 or 11, 64-bit | MSI (per-user install, no admin rights needed) |
| **Linux** | 64-bit Debian/Ubuntu or Fedora/RHEL-family | DEB or RPM |
| **Browser** | Any modern browser on the same local network | Bundled WebDAV & browser UI hosted by Android or desktop |

Every [GitHub Release](https://github.com/Code-xed/LoBBY/releases) ships the Android APK, Windows MSI, Linux DEB, and Linux RPM together from the same commit and version. Download the latest packages from the [releases page](https://github.com/Code-xed/LoBBY/releases/latest) or the [LoBBY website](https://code-xed.github.io/LoBBY/).

[![Get it on Orion Store](https://raw.githubusercontent.com/RookieEnough/Orion-Store/main/assets/orion-badge.png)](https://rookieenough.github.io/Orion-Data/app/?id=lobby)

## Preview

Android app screenshots — the Windows and Linux desktop clients share the same Compose Multiplatform design system and core transfer workflow.

<div align="center">
  <table>
    <tr>
      <td align="center"><img src="docs/assets/lobby-screenshot.jpg" width="175" alt="LoBBY Android app home screen showing the nearby-device radar" /></td>
      <td align="center"><img src="docs/assets/lobby-screenshot-1.jpg" width="175" alt="LoBBY Android device discovery over local Wi-Fi" /></td>
      <td align="center"><img src="docs/assets/lobby-screenshot-2.jpg" width="175" alt="LoBBY Android file selection queue" /></td>
      <td align="center"><img src="docs/assets/lobby-screenshot-3.jpg" width="175" alt="LoBBY Android active encrypted transfer progress" /></td>
      <td align="center"><img src="docs/assets/lobby-screenshot-4.jpg" width="175" alt="LoBBY Android transfer history" /></td>
    </tr>
  </table>
</div>

## Features

### Across Android, Windows, and Linux

- **Automatic local discovery:** Finds nearby LoBBY devices over mDNS (`_lobby._tcp.`) and shows platform badges, display names, and avatars.
- **Pair once, trust thereafter:** Persistent P-256 device identities, a 6-digit ECDH verification code on first contact, and trusted-peer management.
- **Encrypted, controllable transfers:** Parallel multi-file workers, pause/resume/cancel/retry, live per-file progress, silent status notifications, transfer history, and terminal Done/Retry states.
- **Photo previews before transfer:** The sender attaches a small JPEG preview of the first image in the signed transfer request and the receiver shows it in the incoming notification before bytes arrive.
- **Profile & avatar sharing:** Display name, avatar preset, and accent colour are advertised over mDNS and exchanged during pairing, then rendered wherever peers appear.
- **WebDAV & browser interface:** Local URL and QR code, file browsing, uploads, downloads, deletes, custom share folders, optional Basic authentication, and an optional HTTPS/TLS listener.
- **Auto-off after inactivity:** Sharing can stop automatically after 15 minutes idle by default (choose Never/Off, 5, 15, 30, or 60 minutes). Native requests, WebDAV/browser traffic, and in-progress transfers reset or postpone shutdown.
- **Throughput benchmark:** Loopback and paired-device speed tests with saved tuning profiles.
- **Shared expressive UI:** Material 3 Frosted Glass, Apple Liquid Glass, iOS Glassmorphism, and Fluent UI presets, plus eight adaptive four-seed color palettes for light and dark, W3C design-token and Tailwind theme import/export, and a palette/mode switcher on the [LoBBY landing page](docs/index.html).

### Android app highlights

- **Share Sheet intake:** Send files directly to LoBBY from other Android apps.
- **Flexible storage:** Storage Access Framework folder chooser with a default `Downloads/LobbyShare` folder.
- **Wi-Fi link advisor:** Detects supported Wi-Fi bands and standards, compares current link capability, and links to Hotspot settings when a faster 5 GHz link is available.
- **Expressive mobile experience:** Pond Radar and Circuit Flash home modes, deterministic space-bot sigils, authored sounds and haptics, onboarding, switchable launcher icons, and Developer Options tools including Brand & Asset Studio and UI Testing Lab.
- **Full lifecycle self-test:** A built-in diagnostic that exercises pairing, previews, notifications, transfer completion, decline, cancellation, history, and cleanup.

### Windows and Linux desktop highlights

- **First-class native client:** The same mDNS discovery, pairing, encrypted send/receive, notifications, history, profile/avatar sharing, and throughput benchmark as Android.
- **Desktop workflow:** Tray icon with Show / Start–Stop / Quit, run the receiver while minimised to tray, and drag-and-drop files onto a device card to send.
- **Rich browser access:** Bundled WebDAV UI assets served by the desktop app, with optional Basic authentication and a separate HTTPS/TLS WebDAV listener.
- **Auto-off and lifecycle parity:** Idle auto-off with the same Never/Off–5–15–30–60 minute options, blocked while an active receive is in progress.
- **Native packaging:** Per-user Windows MSI, plus DEB and RPM packages for 64-bit Linux distributions.

## Getting Started

1. Download and install the package for each device from the [latest release](https://github.com/Code-xed/LoBBY/releases/latest): Android APK, Windows MSI, or Linux DEB/RPM.
2. Launch LoBBY and allow it through your firewall on private/local networks if prompted.
3. Start discovery and receiving:
   - **Android:** tap the power icon on the Home radar and grant storage access (defaults to `Downloads/LobbyShare`) or choose a folder.
   - **Windows / Linux:** open **Devices** and start discovery; the receiver listens on port `8765` by default.
4. Pick a nearby device, confirm the 6-digit verification code on first contact, then send or receive files. Android and desktop devices can pair and transfer in either direction.
5. On desktop, you can also drag files straight onto a device card. On Android, you can share files to LoBBY from another app.
6. To share with a device that does not have LoBBY installed, enable **WebDAV & Browser access** and open the local URL or QR code from its browser.

## Performance, Security & Compatibility

- **Target throughput:** `60 MB/s` median sustained native payload rate on capable `5 GHz` / `6 GHz` Wi-Fi devices. There is no artificial bandwidth cap; actual speeds depend on link band, storage, and hardware.
- **Native transfer security:** Signed device identities, authenticated sessions, and AES-GCM-encrypted payload chunks. Native HTTP control metadata does not have a TLS wrapper yet, so use trusted local networks.
- **WebDAV & browser security:** Browser/WebDAV endpoints are unencrypted by default for compatibility. Enable the optional Basic authentication and HTTPS/TLS options when needed, use only on trusted private networks, and turn sharing off when finished.
- **Platform interoperability:** Android, Windows, and Linux native clients interoperate directly. iOS native backends and macOS packaging are not yet available.
- **Compatibility:** Current releases are prereleases in the `v0.9.x-alpha` series; keep all devices on compatible versions for the newest Direct P2P, avatar, preview, and auto-off features.

<details>
<summary><strong>Known Limitations & Roadmap</strong></summary>

### Known Limitations

- **Android hotspot auto-switching:** Third-party Android apps cannot programmatically switch `SoftApConfiguration` (`2.4 GHz` ↔ `5 GHz` / Wi-Fi 6) without privileged permissions; LoBBY detects mismatches and links to Hotspot settings.
- **Platform backends:** `:shared` compiles for Android, Desktop JVM, and iOS targets. Native LAN/Wi-Fi Direct and Direct P2P backends are bundled for **Android, Windows, and Linux**; iOS still uses stub ports and macOS has no packaged app yet.
- **Process-death sender resume:** Live pause/resume, transient retries, and receiver-side session restoration work, while durable sender resume across full app process kills is not yet persisted.
- **Browser-only clients:** Browser-only devices aren't mDNS-discoverable and connect via the local URL or QR code.
- **Android-specific helpers:** Wi-Fi band/hotspot helpers, Share Sheet intake, SAF pickers, haptics, and mobile permissions are Android-only by design.

### Roadmap

- [ ] Switchable **Wi-Fi Direct (`5 GHz`)** direct P2P transfer mode (`WifiP2pManager`)
- [ ] Optional **Shizuku** hotspot band auto-tuning
- [ ] Durable sender chunk checkpoints across process restarts
- [ ] macOS desktop packaging and iOS discovery/transfer backends
- [ ] TLS/HTTPS for native transfer control metadata
- [ ] Richer pre-accept previews for video and additional formats, plus Compose macrobenchmark profiles

</details>

## FAQ

<details>
<summary><strong>Is LoBBY Android-only?</strong></summary>

No. LoBBY has native clients for **Android, Windows 10/11, and 64-bit Linux**, plus browser/WebDAV access hosted by the Android and desktop apps. Android, Windows, and Linux devices discover and transfer files directly in any combination — none of them is a companion or viewer-only client.

</details>

<details>
<summary><strong>Does LoBBY need an internet connection or account?</strong></summary>

No. Everything runs on your local Wi-Fi or LAN. There are no sign-ups, cloud relays, or internet dependencies.

</details>

<details>
<summary><strong>Are LoBBY transfers encrypted?</strong></summary>

Native LoBBY-to-LoBBY transfers use persistent P-256 device identities, 6-digit pairing verification, authenticated sessions, and AES-GCM-encrypted file payloads. The separate WebDAV/browser interface is unencrypted by default; optional Basic authentication and HTTPS/TLS are available, and it should only be used on trusted private networks.

</details>

<details>
<summary><strong>Is there an iPhone, iPad, or macOS app?</strong></summary>

Not yet. The shared Compose Multiplatform codebase includes iOS targets, but native iOS discovery/transfer backends and macOS packaging are still on the roadmap. Current releases ship Android, Windows, and Linux packages.

</details>

<details>
<summary><strong>Does LoBBY work with devices that do not have the app installed?</strong></summary>

Yes, over a browser. Enable **WebDAV & Browser access** on an Android or desktop device and open its local URL or QR code from any browser on the same network.

</details>

<details>
<summary><strong>Is LoBBY free and open source?</strong></summary>

Yes. LoBBY is open source under the Apache-2.0 license.

</details>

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
| **Shared UI, state & protocol (`:shared`)** | Compose Multiplatform `1.7.3`, Kotlin `2.0.21` (`commonMain` UI/state/design tokens for Android, Desktop JVM & iOS + `jvmSharedMain` shared protocol, crypto, pairing, transfer, benchmark & WebDAV core for Android and Desktop), Phosphor Icons `1.0.0`, W3C DTCG design tokens + TailwindThemeMaker CSS/JSON |
| **Android app (`:app`)** | Package `com.codexed.lobby` (`com.codexed.lobby.debug` for side-by-side debug builds), minSdk `26`, targetSdk `35`, Java `17`, Android Keystore P-256 ECDH + AES-GCM, NSD/mDNS (`_lobby._tcp.`), NanoHTTPD `2.3.1`, ZXing `3.5.3`, `SoundPool`, `VibrationEffect` |
| **Desktop app (`:desktopApp`)** | Compose Desktop JVM client for Windows and Linux with modularized UI (`LobbyDesktopUi`, `DevicesScreen`, `TransfersScreen`, `SettingsScreen`, `DesktopChrome`, `DesktopDialogs`), shared `Lobby*` components, mDNS discovery, pairing, encrypted transfers, notifications, history, profile/avatars, throughput benchmark, tray lifecycle, drag-and-drop sending, and bundled WebDAV/browser UI with optional auth and TLS |
| **Browser interface (`WebDAV-UI/`)** | React `18.3.1`, TypeScript `5.6.3`, Tailwind CSS `3.4.17`, Vite `5.4.11`, Lucide icons `0.460.0` |
| **CI / Delivery** | GitHub Actions: `android-build.yml` for signed Android builds, `desktop.yml` for Windows/Linux tests and release packaging, `branch-ci.yml` for Android validation, `shared-ios.yml` for iOS `:shared` compilation (`macos-15`), and `release.yml` for complete Android/Windows/Linux releases |

## Documentation

- [LoBBY website](https://code-xed.github.io/LoBBY/) — platform overview, downloads, and FAQ
- [`docs/NETWORK_ARCHITECTURE.md`](docs/NETWORK_ARCHITECTURE.md) — discovery, pairing, encrypted chunk transfer protocol, and platform notes
- [`docs/DESKTOP_PARITY.md`](docs/DESKTOP_PARITY.md) — Windows/Linux desktop feature parity with Android
- [`WebDAV-UI/README.md`](WebDAV-UI/README.md) — browser WebDAV frontend build and interface workflow
- [`CHANGELOG.md`](CHANGELOG.md) — historical milestone summary (GitHub Release notes are generated per platform from commit history by [`.github/scripts/release_notes.py`](.github/scripts/release_notes.py))

---

## License & Links

LoBBY's original source code and documentation are licensed under the [**Apache License 2.0**](https://www.apache.org/licenses/LICENSE-2.0) — see [`LICENSE`](LICENSE), [`NOTICE`](NOTICE), and [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

- **Source code:** https://github.com/Code-xed/LoBBY
- **Website:** https://code-xed.github.io/LoBBY/
- **Releases:** https://github.com/Code-xed/LoBBY/releases
- **Support:** https://buymeacoffee.com/codexed
