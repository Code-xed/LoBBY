# Desktop parity with Android

Desktop (Windows/Linux) is a first-class native LoBBY client. This document tracks
the work to bring it to the same user-facing feature set as the Android app.

Parity means the same **capabilities and outcomes**. Mobile-only integrations
(Android Share Sheet, SAF pickers, Wi-Fi/hotspot helpers, haptics, phone permissions)
map to their desktop equivalents rather than being copied literally. macOS packaging
and iOS backends remain separate roadmap items.

## Milestones

### D1 — Identity, profile and trust (complete)
- [x] Persistent desktop identity and trusted peers
- [x] Display-name editing and mDNS name advertisement
- [x] Avatar preset + colour selection, persisted and advertised over mDNS
- [x] Avatar sent and received in pairing requests/responses, persisted in trusted peers
- [x] Render peer avatars from Android (and other desktop) profiles
- [x] Trusted-peer rename and revoke controls

### D2 — Transfers and notifications (complete)
- [x] Sender embeds the first-image JPEG preview; receiver decodes it before data arrives
- [x] Incoming request card shows the image preview and full file list
- [x] Desktop OS tray notifications for incoming requests and completed transfers
- [x] Success/failure terminal states with explicit Done/Retry actions
- [x] Per-file progress and a transfer queue card matching Android's incoming card
- [x] Parallel files/chunks with Android transfer profiles and custom ceilings
- [x] History filters, details and completed-file actions
- [x] Peer/direction automatic benchmark with persisted profiles, shared with Android
- [x] Settings throughput test: loopback or paired-device target, fixed 1/4/8/16 MiB
      payload or a custom file capped at 16 MiB, progress, cancel and recent results

### D3 — WebDAV and browser mode (complete)
- [x] Enable/disable WebDAV server alongside native transfers
- [x] Folder listing, ranged downloads, uploads, deletes and HEAD (file-backed)
- [x] Bundle the rich WebDAV-UI assets from CI, matching Android's browser interface
- [x] Self-contained browser UI fallback served when the rich bundle is unavailable
- [x] Copyable local URL and QR code
- [x] Optional Basic authentication
- [x] Optional HTTPS listener on a separate WebDAV-only port, using a PKCS#12 keystore
- [x] WebDAV request activity resets the idle auto-off timer

### D4 — Desktop shell and lifecycle (complete)
- [x] Tray icon with Show / Start–Stop / Quit
- [x] Minimise-to-tray and run receiver while the window is hidden
- [x] Auto-off after inactivity (Off / 5 / 15 / 30 / 60 min), matching Android
- [x] Idle shutdown blocked while a receive is active; reason shown in the UI
- [x] Theme mode/pack selection through the shared expressive theme, plus adaptive palette collections persisted independently
- [x] Drag-and-drop files onto a device card to send them

### D5 — Deliberate exclusions (mobile-only or later platform work)
- Android Share Sheet intake → desktop drag-and-drop and the native Send picker
- SAF/MediaStore pickers → native file chooser and plain folders
- Wi-Fi band/hotspot helpers and mobile permissions → not applicable on desktop
- Haptics and Android sound pools → optional desktop UI sounds, not parity-critical
- Onboarding carousel/radar customisers → expressive polish, tracked separately
- macOS packaging and iOS backends → roadmap, not part of this milestone

## Remaining follow-ups
None for D1–D4. D5 remains the deliberate mobile-only and future-platform list.

## Verification
- Desktop CI: `:desktopApp:test` plus Windows MSI and Linux DEB/RPM install smoke tests.
- Desktop CI builds `WebDAV-UI` into `app/src/main/assets/webdav` before compiling so the
  rich browser UI ships in desktop packages; tests also cover the built-in fallback.
- Desktop tests cover loopback benchmark persistence and temporary-trust cleanup,
  benchmark receiver authorization/cleanup, and dropped-file resolution.
- Cross-platform pairing/avatar/preview/WebDAV checks against an Android debug build.
- Manual Windows/Linux smoke test before a public release.
