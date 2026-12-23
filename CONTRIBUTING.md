# Contributing to LoBBY

Thanks for helping improve LoBBY. This guide covers the basics for reporting
issues and sending focused pull requests.

## Project architecture

LoBBY is a Kotlin and Compose Multiplatform project with Rust Direct P2P
support:

- `:app` — Android client.
- `:desktopApp` — Windows and Linux desktop client and packaging.
- `:shared` — shared KMP protocol, state, and Compose UI. `commonMain` must stay
  free of JVM-only APIs (`java.*`, JCA, `org.json`, and similar) so the iOS
  targets continue to compile.
- `:plugins:remote-connectivity` — public Kotlin API for the native P2P runtime.
- `remote-p2p/` — Rust Direct P2P core, UniFFI layer, and binding configuration.
- `WebDAV-UI/` — offline React/Tailwind browser interface bundled into the
  Android and desktop apps.

Native Direct P2P is relay-free by design: keep it direct, with no TURN, relay,
or circuit fallback paths and no stub fallback in Android/desktop builds.

See [`README.md`](README.md), [`docs/REMOTE_P2P.md`](docs/REMOTE_P2P.md),
[`remote-p2p/README.md`](remote-p2p/README.md), and
[`WebDAV-UI/README.md`](WebDAV-UI/README.md) for architecture details.

## Issues

- Search existing issues before opening a new one.
- Include the platform/package, LoBBY version, steps to reproduce, expected vs.
  actual behavior, and relevant logs or screenshots.
- Remove personal paths, file names, and other sensitive data before posting
  logs or screenshots.

## Pull requests

1. Open a topic branch from `main` and keep changes focused.
2. Do not commit generated build outputs, local toolchains, signing keys, or
   release artifacts.
3. Keep Android, Windows, and Linux behavior aligned where a shared feature is
   involved.
4. Add or update tests when changing shared protocol, crypto, transfer, or
   native P2P behavior.
5. Update documentation when behavior, setup, or user-facing features change.
6. If you add or change a direct runtime dependency, update
   [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) with its version, license,
   and project link.

Release publishing is maintainer-managed. Do not modify
`.github/workflows/release.yml` or publish releases from a pull request without
prior maintainer approval.

## Validation

GitHub Actions is the authoritative validation path:

- `.github/workflows/branch-ci.yml` — Android/shared validation for affected
  changes.
- `.github/workflows/desktop.yml` — desktop tests and Windows/Linux packaging.
- `.github/workflows/remote-p2p.yml` — Rust formatting, clippy, and workspace
  tests.
- `.github/workflows/shared-ios.yml` — iOS `:shared` compilation checks.
- `.github/workflows/remote-p2p-integration.yml` — Windows native P2P
  integration and staging checks.

Run the relevant local checks when practical, but keep PRs small and avoid
triggering unnecessary full CI runs or uploading large artifacts. Follow the
existing Kotlin/Compose style and keep Rust changes formatted with
`cargo fmt --all`.

## License

LoBBY's original source code and documentation are licensed under the
[Apache License 2.0](LICENSE). By submitting a contribution, you agree that it
is provided under the same license. Third-party components remain under their
respective licenses; see [`NOTICE`](NOTICE) and
[`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
