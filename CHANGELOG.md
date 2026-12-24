# Changelog

> Note: Automated GitHub Release changelogs are generated from commit messages by [`.github/scripts/release_notes.py`](.github/scripts/release_notes.py) in the release workflow. This file tracks high-level milestone summaries.

## 0.9.0-alpha (in development)

- Direct P2P (relay-free Iroh/QUIC) now ships natively in Android, Windows, and Linux builds — no opt-in flag or stub fallback — with Rust/UniFFI libraries bundled in debug and release packages.
- Added Direct P2P controls to Sharing settings: node status/start–stop, peer ID copy, internet discovery, invite share/copy/QR, paste-and-pair, trusted-peer management with immediate revocation refresh, and loopback diagnostics.
- Added an Android share-sheet mode chooser (Direct P2P, Wi-Fi Direct, LAN) that preserves shared files and routes Direct P2P without paired peers to Home.
- Added a reusable, feature-gated **What's New** onboarding overlay and restyled it with a tonal bento layout; refreshed the Transfers device grid with P2P/Wi-Fi Direct/LAN badges and device details.
- Android, Windows, and Linux release workflows now build and verify the native P2P libraries in packaged artifacts.
- Added eight adaptive four-seed color palettes (Lobby Signal, Cobalt, Orchid, Crimson, Amber, Evergreen, Lagoon, Terracotta) that recolor any theme in light/dark while preserving its shapes and motion, persisted on Android and desktop and selectable on the landing page alongside System/Light/Dark modes.

## 0.8.0-alpha (in development)

- Added a Compose Desktop client for **Windows and Linux** with native mDNS discovery, pairing, encrypted transfers, transfer history, Windows MSI, Linux DEB/RPM packaging, and a combined release pipeline.
- Branch CI now builds only the platforms affected by a change; manual releases still build Android, Windows, and Linux together and generate platform-specific release notes.
- Modularized Android shell (`MainActivity`, state controllers, route host, and modal overlays) and added type-safe `LobbyRoute` / `LobbyNavigator` navigation with directional transitions.
- Added skippable **First-Launch Guide** onboarding slides after the splash animation.
- Redesigned Settings Hub with a colorful **Bento grid** (`LobbyExpressiveShape` silhouettes and saturated HSL tonal fills), merged **Sounds & haptics**, compact hero `Back` headers, **Developer Options** gating for Brand Studio & UI Testing Lab, and a merged About showcase with live version pill.
- Updated **Circuit Flash** radar with automatic Dark/Light background counterparts (plus manual per-mode override) and moved its customizer into a modal sheet.
- Redesigned `IncomingTransferCard` with Completed/Active tabs and file actions, added thumbnails to `QueuedFilesPreviewSheet`, merged Home `Recent transfers` (up to 4 entries + `View all`), and dynamically synced queued file status.
- Moved project documentation and branding screenshots under `docs/`.

## 0.7.x-alpha

- Rebranded app and repository to **LoBBY** (`com.codexed.lobby`) with animated brand splash, Floyd-Steinberg dithered logo options, and Brand Studio debugger.
- Added **Circuit Flash** dot-matrix discovery radar as the default Home radar, with live customization presets and accent syncing.
- Added unified **File & Folder Selector** sheet (`All / Files / Folders`, live search, `Name / Size / Date / Type` sorting, `List / Detail / Grid` views, downsampled image/video thumbnails & APK app icons, persistent SAF folder mounts, per-folder scroll memory, and a debug cache toggle).
- Added virtualized `QueuedFilesPreviewSheet` (`LazyColumn`) and fixed `FilePreviewStack` / `LobbyOutlinedButton` layout issues.
- Updated default **Material 3** theme palette (warm stone light & pure AMOLED dark with lavender/mint accents) plus universal design-token theme importer (`TailwindThemeMaker` / W3C tokens).
- Added **Report a bug** shortcut in About linking to GitHub Issues.

## 0.6.0-alpha

- Added switchable **5 GHz Wi-Fi Direct** transport alongside mDNS LAN discovery, plus Wi-Fi band/standard probing and Smart Hotspot link negotiation.
- Added pause/resume controls and automatic transient chunk retries for active transfers.
- Replaced history disk polling with event-driven updates and added per-event sound & haptic intensity controls.

## 0.5.0-alpha

- Added persistent Android Keystore device identities and signed first-time pairing with six-digit verification-code comparison.
- Added trusted-device management and optional automatic acceptance for trusted peers; Ask every time remains the default.
- Added receiver-side accept/decline requests before native uploads.
- Added ECDH-derived AES-GCM encrypted native chunks, signed transfer metadata, HMAC session authentication and replay protection.
- Added concurrent multi-file transfers and parallel chunk connections per file behind a global adaptive scheduler.
- Added Battery Saver, Balanced, Performance, Maximum Throughput and Custom profiles, including adjustable concurrency, chunk and buffer limits.
- Added signed synthetic network/receiver-cache benchmarks with three samples per configuration and saved per-peer/direction results.
- Added live sender and receiver progress, per-file progress, throughput and ETA, retries and cancellation.
- Added receiver-side transfer manifest/chunk restoration and temporary-file finalization with conflict-safe names.
- Added foreground receiving service, Android notifications, in-app Inbox/history and open/share actions.
- Preserved the browser compatibility interface and existing direct HTTP upload route; that legacy route remains unauthenticated and unencrypted.
- Updated the GitHub Actions release version to `0.5.x-alpha`.

## 0.4.0-alpha

- Reworked the Android app home screen with a softer neutral surface, status card and floating bottom navigation pill.
- Added in-app Privacy Policy, Copyright & Credits, and Support information pages.
- Replaced the directory listing implementation with a live, non-recursive listing. SAF providers are queried through `DocumentsContract` where supported, with a `DocumentFile` fallback.
- Added HTTP byte-range responses (206), invalid-range responses (416), `Accept-Ranges`, `Content-Range`, `Content-Length`, `HEAD`, and ETag headers for shared files.
- File content is streamed with bounded buffers; the server does not load whole files into memory.
- Preserved the pluggable website folder and existing file API routes.

## Earlier foundation work

- Reorganized the app into Home, Settings, About and Help destinations.
- Added Android NSD/mDNS advertisement and discovery for `_lobby._tcp.`.
- Added native device selection and Android Share Sheet intake for one or multiple files.
- Preserved the existing browser transfer path and QR/link fallback.
- Added `docs/NETWORK_ARCHITECTURE.md` documenting the protocol direction and iOS constraints.
- Kept Wi-Fi Direct out of the connection strategy.

## Known alpha limitations

- Browser-only devices are not mDNS-discoverable; use the receiver's local URL/QR fallback.
- The browser compatibility upload API is unauthenticated and unencrypted; use only on trusted networks.
- Sender-side durable resume after app process death/relaunch is not yet implemented. Native per-chunk retries and receiver-side restoration are available while the current sender operation remains active.
- Automatic hotspot creation, QR Wi-Fi joining, iOS, Windows and Linux clients are not included.
