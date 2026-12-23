# `:plugins:remote-connectivity`

Stable public Kotlin plugin API (Phase 8) for LoBBY's relay-free direct P2P
engine.

- Pure Kotlin/JVM module with **no native binaries, Rust dependencies, or network
  code**.
- Exposes `RemoteP2P`, `RemotePeerConnection`, `RemoteP2pPlugin`,
  `RemoteP2pPluginRegistry`, `UnavailableRemoteP2P`, value types (`PeerId`,
  `Invitation`, `ShareManifest`, `Transfer`, `PingResult`, `RemoteP2pConfig`),
  and fail-closed `RemoteP2pException` categories.
- **No relay/TURN configuration exists** in the public API. All trust,
  revocation, manifest, and no-relay enforcement remain strictly in the Rust
  core (`remote-p2p/lobby-p2p-core`).
- Native adapters bundled in Android, Windows, and Linux builds:
  - Android: `app/src/remoteP2pNative/java/app/localbridge/p2p/AndroidRemoteP2P.kt`
  - Desktop/Windows/Linux: `desktopApp/src/remoteP2pNative/kotlin/app/localbridge/p2p/DesktopRemoteP2P.kt`
