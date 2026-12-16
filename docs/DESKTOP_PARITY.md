# Desktop parity with Android

Desktop (Windows/Linux) is a first-class native LoBBY client. This document tracks
the work to bring it to the same user-facing feature set as the Android app.

Parity means the same **capabilities and outcomes**. Mobile-only integrations
(Android Share Sheet, SAF pickers, Wi-Fi/hotspot helpers, haptics, phone permissions)
map to their desktop equivalents rather than being copied literally. macOS packaging
and iOS backends remain separate roadmap items.

## Milestones

### D1 — Identity, profile and trust (in progress)
- [x] Persistent desktop identity and trusted peers (already present)
- [x] Display-name editing and mDNS name advertisement (already present)
- [ ] Avatar preset + colour selection, persisted and advertised over mDNS
- [ ] Avatar sent and received in pairing requests/responses, persisted in trusted peers
- [ ] Render peer avatars from Android (and other desktop) profiles
- [ ] Trusted-peer rename and revoke controls (revoke present; rename missing)

### D2 — Transfers and notifications
- [ ] Sender embeds the first-image JPEG preview; receiver decodes it before data arrives
- [ ] Incoming request card shows the image preview and full file list
- [ ] Desktop OS tray notifications for incoming requests and completed transfers
- [ ] Success/failure terminal states with explicit Done/Retry actions
- [ ] Per-file progress and a transfer queue card matching Android's incoming card
- [ ] Parallel files/chunks with Android transfer profiles and custom ceilings
- [ ] Peer/direction benchmark and persisted tuning (Android has this; desktop does not)
- [ ] History filters/details and completed-file actions

### D3 — WebDAV and browser mode
- [ ] Enable/disable WebDAV server alongside native transfers
- [ ] Folder listing, ranged downloads, uploads, deletes and HEAD (file-backed)
- [ ] Bundled WebDAV-UI interface picker and static website fallback
- [ ] Copyable local URL and QR code
- [ ] Optional Basic authentication
- [ ] Optional HTTPS/PKCS#12 listener
- [ ] WebDAV activity resets the idle auto-off timer

### D4 — Desktop shell and lifecycle
- [ ] Tray icon with Show / Start–Stop / Quit
- [ ] Minimise-to-tray and run receiver while the window is hidden
- [ ] Auto-off after inactivity (Off / 5 / 15 / 30 / 60 min), matching Android
- [ ] Idle shutdown blocked while a receive is active; reason shown in the UI
- [ ] Theme mode/pack selection through the shared expressive theme
- [ ] Drag-and-drop files onto a device card

### D5 — Deliberate exclusions (mobile-only or later platform work)
- Android Share Sheet intake → desktop drag-and-drop/open-with
- SAF/MediaStore pickers → native file chooser and plain folders
- Wi-Fi band/hotspot helpers and mobile permissions → not applicable on desktop
- Haptics and Android sound pools → optional desktop UI sounds, not parity-critical
- Onboarding carousel/radar customisers → expressive polish, tracked separately
- macOS packaging and iOS backends → roadmap, not part of this milestone

## Verification
- Desktop CI: `:desktopApp:test` plus Windows MSI and Linux DEB/RPM install smoke tests.
- Cross-platform pairing/avatar/preview/WebDAV checks against an Android debug build.
- Manual Windows/Linux smoke test before a public release.
