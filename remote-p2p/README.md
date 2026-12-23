# LoBBY Remote P2P (experimental)

This directory contains the Rust slices of the relay-free LoBBY Remote P2P engine
described in `Implementation Sketches Don't Track/P2P-DRAFT.md` (8 phases total).

## Crates

- **`lobby-p2p-core`** — direct-only Iroh/QUIC endpoint, trust allowlist enforced
  through Iroh endpoint hooks, signed pairing invitations, persisted trust
  snapshots, optional trust-gated Mainline DHT discovery, and framed application
  protocols over bidirectional QUIC streams.
- **`lobby-p2p-ffi`** — UniFFI wrapper for identity export, invitation pairing,
  trust snapshots, direct connections, discovery-backed peer resolution, and
  ping/pong plus an `uniffi-bindgen` binary for generating Kotlin/Swift
  bindings in later integration phases.

## Current slices

### Phase 1 — direct authenticated transport

- All Iroh relay transports, address lookups, and port mapping are disabled:
  `RelayMode::Disabled`, `clear_relay_transports()`, `clear_address_lookup()`,
  `AddrFilter::ip_only()`, and `PortmapperConfig::Disabled`.
- Peers dial by Ed25519 endpoint identity plus direct UDP socket addresses.
- `EndpointHooks::before_connect` and `EndpointHooks::after_handshake` gate the
  main application ALPN on the trust allowlist.
- The same allowlist is rechecked by the accept loop and request handler so
  revocation also stops existing sessions.
- Application protocol frames carry magic, version, kind, and bounded payload
  length (`64 KiB` max), starting with authenticated ping/pong.

### Phase 2 — identity, pairing, and revocation

- Node identities are Ed25519 keys and can be exported from the core for secure
  persistence across restarts.
- `create_invitation()` produces a signed, expiring, single-use
  `lobby-pair-v1:<hex>` token containing the inviter identity, nonce, expiry,
  and direct socket addresses.
- `accept_invitation()` dials the invited address on the dedicated
  `lobby-p2p-pair/1` ALPN, presents the invitation, verifies the inviter's
  signed acceptance record, and records mutual trust. The inviter consumes the
  invitation nonce atomically so replays fail.
- `revoke_peer()` removes trust immediately and records a revocation tombstone.
  `trust_peer()` explicitly restores trust.
- `export_trust_snapshot()` / `import_trust_snapshot()` persist trusted device
  records, revocations, and consumed invitation nonces across restarts.

### Phase 3 — Mainline DHT peer discovery

- Optional, opt-in `DhtDiscoveryConfig` on `NodeConfig` enables Mainline DHT
  address lookup through `n0-mainline` BEP44 mutable items and signed pkarr
  endpoint records (`iroh-dns`). When unset, nodes create no DHT client, publish
  nothing, and accept only explicit direct addresses.
- Publishing exposes signed, expiring announcements containing only direct IP
  socket addresses; relay and custom addresses are rejected and never
  published. Records are refreshed and re-signed on the configured interval,
  and stale or far-future announcements fail closed.
- `resolve_peer()`, `connect_peer()`, and `ping_peer()` check the local trust
  allowlist before any DHT lookup and again before dialing; discovery never
  grants access and the endpoint handshake/request gates still enforce trust.
  Revoking a peer immediately blocks discovery-based connections.
- Discovery records are public signed pkarr/BEP44 records keyed by endpoint
  identity, matching Iroh's Mainline DHT model: enabling discovery exposes the
  node's current direct IP addresses to DHT observers. It is opt-in and must not
  carry private swarm metadata; secret-derived lookup keys and encrypted private
  swarm records are deferred to the private swarm phase.
- The UniFFI wrapper exposes `new_with_discovery()`, `resolve_peer()`,
  `connect_peer()`, and `ping_peer()`.

### Phase 4 — direct-only NAT traversal

- `ConnectivityConfig` configures opt-in router port mapping (UPnP/PCP/NAT-PMP
  via Iroh's `portmapper` feature, default off), bounded simultaneous-open
  hole-punching rounds, per-attempt timeout, and total timeout. Relay
  transports remain cleared and disabled unconditionally.
- `order_direct_candidates()` filters unusable addresses, deduplicates, and
  orders candidates: global IPv6 → public IPv4 → private IPv6 → private IPv4 →
  loopback.
- `candidate_addresses()`, `connect_with_report()`, and
  `connect_peer_with_report()` expose structured `ConnectivityReport`
  diagnostics and fail closed with `P2pError::NoDirectRoute` when no direct
  route succeeds.
- UniFFI exposes `new_with_nat_traversal()`, `candidate_addresses()`,
  `connect_with_report()`, and `connect_peer_with_report()`.

### Phase 5 — single-source resumable BLAKE3 file transfer

- `FileManifest` signs sanitized basenames, file size, 32 KiB chunk size,
  BLAKE3 root hash, and per-chunk BLAKE3 hashes with the owner's Ed25519 key
  (`lobby-file-v1:<hex>`).
- `ShareRegistry` restricts serving strictly to explicitly shared files and
  re-verifies chunk hashes on read.
- Adds bounded `KIND_CHUNK_REQUEST` / `KIND_CHUNK_RESPONSE` frames inside
  `lobby-p2p/1`, with trust rechecked on every chunk request.
- Resumable downloads persist a `.lobby-part` file and atomic `.lobby-state`
  bitmap, skip already-verified chunks, and verify the full-file BLAKE3 root
  hash before renaming to the destination.
- UniFFI exposes `share_file()`, `unshare_file()`, and
  `PeerConnection::download_file()`.

### Phase 6 — multi-source private swarm

- `SwarmSecret` derives opaque lookup keys and ChaCha20-Poly1305 record keys
  via BLAKE3; `SwarmRecord::seal()` / `open()` keep membership and availability
  encrypted.
- Adds `KIND_BITFIELD_REQUEST` / `KIND_BITFIELD_RESPONSE` on `lobby-p2p/1`.
- `select_rarest_first()` schedules missing chunks rarest-first with balanced
  peer ordering; `P2pNode::download_from_swarm()` fetches across trusted direct
  peers with per-chunk fallback, BLAKE3 verification, resume, and optional
  seeding.
- UniFFI exposes `fetch_bitfield()` and `download_from_swarm()`.

### Phase 7 — Android and Windows/desktop integration (opt-in)

- `remote-p2p/lobby-p2p-ffi/uniffi.toml` configures generated Kotlin bindings
  (`app.localbridge.p2p.ffi`) and renames that avoid collisions with generated
  `AutoCloseable.close()` handling: `P2pNode.bindDirect`,
  `P2pNode.shutdown`, and `PeerConnection.closeConnection`.
- `remote-p2p/uniffi/android.toml` and `desktop.toml` supply target-specific
  global UniFFI configuration, including Android cleaner / Java 8 compatibility.
- Android debug builds always build the Rust library with `cargo ndk` for
  `arm64-v8a`, `armeabi-v7a`, and `x86_64`, generate bindings, package
  `liblobby_p2p_ffi.so` via generated `jniLibs`, and compile against JNA +
  coroutines. Android release builds opt in with
  `-Plobby.experimental.remoteP2p=true` and otherwise use platform stubs.
- Desktop/Windows opt-in builds build the host `lobby_p2p_ffi` library, generate
  bindings, stage the native library under Compose `appResourcesRootDir`, and
  resolve it at runtime from an explicit override, Compose resources, or Cargo
  build output. Missing native libraries fail closed as unavailable.
- Shared diagnostics add an additive `RemoteP2pDiagnosticsSection` only when the
  provider is available; default builds use platform stubs and keep existing UI
  and screenshots unchanged.
- The loopback diagnostics self-test binds two nodes on `127.0.0.1:0` with
  discovery disabled, establishes mutual trust and direct QUIC paths, verifies
  authenticated pings, and closes cleanly without relay or external network use.
- `.github/workflows/remote-p2p-integration.yml` validates opt-in desktop
  integration on PRs and manual dispatch; `.github/workflows/branch-ci.yml`
  validates the unified Android debug APK with native P2P libraries.

### Phase 8 — public plugin API

- Standalone `:plugins:remote-connectivity` module defines the stable Kotlin
  `RemoteP2P`, `RemotePeerConnection`, `RemoteP2pPlugin`, and
  `RemoteP2pPluginRegistry` interfaces with no native dependencies and no
  relay/TURN options.
- Opt-in `AndroidRemoteP2pPlugin` and `DesktopRemoteP2pPlugin` adapters wrap
  `lobby-p2p-ffi` behind `-Plobby.experimental.remoteP2p=true`, keeping all
  security checks in `lobby-p2p-core`.

iOS native library packaging remains deferred.

## Local commands (CI is authoritative)

```sh
cd remote-p2p
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
```

GitHub Actions runs these checks in `.github/workflows/remote-p2p.yml` for
changes under `remote-p2p/**`.
