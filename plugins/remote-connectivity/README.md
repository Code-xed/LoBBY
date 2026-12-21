# `:plugins:remote-connectivity`

Stable public Kotlin plugin API (Phase 8) for LoBBY's experimental relay-free
direct P2P engine.

- Pure Kotlin/JVM module with **no native binaries, Rust dependencies, or network
  code** — safe for default and F-Droid builds.
- Exposes `RemoteP2P`, `RemotePeerConnection`, `RemoteP2pPlugin`,
  `RemoteP2pPluginRegistry`, `UnavailableRemoteP2P`, value types (`PeerId`,
  `Invitation`, `ShareManifest`, `Transfer`, `PingResult`, `RemoteP2pConfig`),
  and fail-closed `RemoteP2pException` categories.
- **No relay/TURN configuration exists** in the public API. All trust,
  revocation, manifest, and no-relay enforcement remain strictly in the Rust
  core (`remote-p2p/lobby-p2p-core`).
- Opt-in native adapters live behind `-Plobby.experimental.remoteP2p=true`:
  - Android: `app/src/remoteP2pNative/java/app/localbridge/p2p/AndroidRemoteP2P.kt`
  - Desktop/Windows: `desktopApp/src/remoteP2pNative/kotlin/app/localbridge/p2p/DesktopRemoteP2P.kt`
