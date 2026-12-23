# Remote P2P (experimental)

LoBBY Remote P2P is an experimental, relay-free direct transport branch targeting
the architecture in `P2P-DRAFT.md`. All 8 planned phases are implemented:
the Rust workspace lives in `remote-p2p/`, Android debug builds bundle the
native Direct P2P integration, and Windows/desktop opt-in packaging sits behind
`-Plobby.experimental.remoteP2p=true`; the public plugin API lives in
`plugins/remote-connectivity/`. Android release builds, desktop default builds,
UI, and screenshots remain unchanged; iOS native packaging remains deferred.

## Implemented slices

### Phase 1 — direct authenticated transport

- **Direct-only Iroh/QUIC endpoint:** built with `RelayMode::Disabled`, relay
  transports cleared, address lookup services cleared, IP-only address filter,
  and port mapping disabled. There is no TURN/relay/circuit fallback.
- **Syncthing-style trust gate:** each node keeps an explicit allowlist of
  Ed25519 endpoint identities. Outgoing dials are rejected before packets are
  sent if the peer is untrusted; incoming and outgoing handshakes are rejected
  after the TLS handshake if the authenticated endpoint identity is not trusted
  or the ALPN is not `lobby-p2p/1`. Revocation is checked again when serving
  requests on existing connections.
- **Framed authenticated protocol:** the first request type is ping/pong with a
  bounded payload (`64 KiB`), protocol magic, and version byte.
- **UniFFI wrapper:** `lobby-p2p-ffi` exposes node creation, trust management,
  local address inspection, direct connection establishment, and ping/pong for
  later Kotlin/Swift integration.

### Phase 2 — identity, pairing, and revocation

- **Persistent identity:** the 32-byte Ed25519 secret key can be exported and
  passed back through `NodeConfig` so a device keeps the same endpoint identity
  across restarts. Secret storage is left to the host platform.
- **Signed invitations:** `create_invitation()` returns an expiring, single-use
  `lobby-pair-v1:<hex>` token signed by the inviter. It contains the inviter
  identity, random nonce, expiry timestamp, and direct socket addresses.
- **Mutual pairing over QUIC:** `accept_invitation()` dials the inviter using
  the dedicated `lobby-p2p-pair/1` ALPN. The inviter verifies the invitation
  signature and identity, atomically consumes the nonce, records the joiner as
  trusted, and returns a signed acceptance record. The joiner verifies that
  record before trusting the inviter. No application session is granted before
  this exchange succeeds.
- **Persistent trust and revocation:** `export_trust_snapshot()` and
  `import_trust_snapshot()` persist trusted device records, revocation records,
  and consumed invitation nonces so replays remain blocked after restart.
  `revoke_peer()` stops existing connections and records a revocation;
  `trust_peer()` explicitly restores trust.
- **UniFFI exposure:** pairing, identity export, trust device listings, and
  snapshot import/export are available in `lobby-p2p-ffi`.

### Phase 3 — Mainline DHT peer discovery

- **Opt-in Mainline DHT discovery:** `DhtDiscoveryConfig` on `NodeConfig`
  configures DHT bootstrap nodes, direct-IP-only publication, announcement
  freshness, lookup timeout, and republish interval. Default nodes remain
  offline with no DHT client or address lookup.
- **Signed, expiring announcements:** publishing stores a signed pkarr endpoint
  record as a BEP44 mutable Mainline DHT item keyed by the endpoint identity.
  Only direct IP socket addresses are published; relay and custom addresses are
  filtered or rejected. Announcements are re-signed and refreshed on the
  configured interval, and lookups reject malformed, expired, far-future,
  wrong-identity, relay-containing, or unusable-address records fail closed.
- **Trust-gated discovery:** `resolve_peer()`, `connect_peer()`, and
  `ping_peer()` refuse untrusted or revoked peers before starting a DHT lookup
  and recheck trust after resolution. Discovery never grants access: the TLS
  identity verification and trust hooks still gate every accepted session and
  request.
- **Privacy scope:** like Iroh's Mainline DHT address lookup, these signed
  pkarr/BEP44 records are public and keyed by endpoint identity, so enabling
  discovery exposes the node's direct IP addresses to DHT observers. The
  feature is opt-in and carries no private swarm metadata. Opaque,
  secret-derived lookup keys and encrypted records for private swarms remain
  deferred to the private swarm phase.
- **UniFFI exposure:** `new_with_discovery()`, `resolve_peer()`,
  `connect_peer()`, and `ping_peer()` are available in `lobby-p2p-ffi`.

### Phase 4 — direct-only NAT traversal

- **Candidate classification and ordering:** `connectivity.rs` filters out
  unusable addresses (port 0, unspecified, multicast), deduplicates candidates,
  and orders them by reachability using stable `std::net` checks: global IPv6,
  public IPv4, private/ULA/link-local IPv6, private/RFC1918/CGNAT IPv4, then
  loopback.
- **Opt-in router port mapping:** enables Iroh's `portmapper` feature
  (UPnP/PCP/NAT-PMP) when `ConnectivityConfig::enable_portmapper` is set,
  defaulting to `false` for local/offline nodes. Relay transports, circuit
  relays, and TURN remain disabled unconditionally.
- **Coordinated direct-only hole punching:** `connect_with_report()` and
  `connect_peer_with_report()` run bounded simultaneous-open direct dial rounds
  within per-attempt and total timeouts, rejecting non-direct paths and failing
  closed with `P2pError::NoDirectRoute` when no direct route succeeds.
- **Structured diagnostics:** `ConnectivityReport` records the selected address,
  its reachability class, round count, and every attempted candidate probe so
  relay-free NAT traversal success rates can be measured directly.
- **UniFFI exposure:** `new_with_nat_traversal()`, `candidate_addresses()`,
  `connect_with_report()`, and `connect_peer_with_report()` are available in
  `lobby-p2p-ffi`.
- **Known boundary:** symmetric NATs and restrictive firewalls that require a
  relay will still fail closed in direct-only mode; real-world WAN testing
  across separate ISPs/cellular networks remains required to measure success
  rates.

### Phase 5 — single-source resumable BLAKE3 file transfer

- **Signed content-addressed manifests:** `FileManifest` uses `blake3` (avoiding
  unstable `iroh-blobs` release churn) to hash every 32 KiB chunk plus the full
  file root hash, signed with the owner's Ed25519 key (`lobby-file-v1:<hex>`).
  File names are sanitized to safe basenames (no separators or `..`).
- **Explicit share allowlist:** `ShareRegistry` serves only files registered
  via `P2pNode::share_file()`. Remote peers never receive arbitrary filesystem
  access. Sender re-hashes every chunk before serving and rejects modified
  files fail closed.
- **Chunked framed protocol:** adds `KIND_CHUNK_REQUEST` and
  `KIND_CHUNK_RESPONSE` on the existing authenticated `lobby-p2p/1` stream
  format within the existing `64 KiB` frame ceiling. Trust is rechecked on
  every chunk request.
- **Resumable verified downloads:** writes verified chunks into a sibling
  `.lobby-part` file with an atomic `.lobby-state` bitmap, skips verified
  chunks on resume, re-hashes the whole file against `root_hash`, and
  atomically renames into place only after verification succeeds.
- **UniFFI exposure:** `share_file()`, `unshare_file()`, and
  `PeerConnection::download_file()` are available in `lobby-p2p-ffi`.

### Phase 6 — multi-source private swarm

- **Private discovery & encrypted records:** `SwarmSecret` derives both an
  opaque DHT lookup key and a ChaCha20-Poly1305 record key via BLAKE3
  domain-separated key derivation. `SwarmRecord::seal()` / `open()` hide peer
  identities, socket addresses, root hashes, and chunk availability from
  observers without the shared secret.
- **Bitfield exchange:** adds `KIND_BITFIELD_REQUEST` and
  `KIND_BITFIELD_RESPONSE` on `lobby-p2p/1`, with trust rechecked on every
  request.
- **Rarest-first multi-source scheduler:** `select_rarest_first()` ranks
  missing chunks by rarity across connected peers and balances fetches across
  holders.
- **Multi-source download & seeding:** `P2pNode::download_from_swarm()`
  verifies per-chunk and whole-file BLAKE3 hashes, falls back to alternate
  trusted peers when one fails or serves bad data, resumes from `.lobby-part`
  / `.lobby-state`, and optionally seeds the finalized file in
  `ShareRegistry`.
- **UniFFI exposure:** `fetch_bitfield()` and `download_from_swarm()` are
  available in `lobby-p2p-ffi`.

### Phase 7 — Android and Windows/desktop integration (opt-in)

- **Opt-in Gradle wiring:** Android debug builds always include the native
  integration in `app` (normal `.debug` package, no separate P2P build). Desktop
  builds and Android release builds still require `-Plobby.experimental.remoteP2p=true`;
  otherwise they compile against platform stubs. Default release builds, UI, and
  screenshots remain unchanged.
- **UniFFI Kotlin bindings:** `remote-p2p/lobby-p2p-ffi/uniffi.toml` configures
  the Kotlin package (`app.localbridge.p2p.ffi`), `lobby_p2p_ffi` shared
  library name, and names that avoid generated `AutoCloseable.close()`
  collisions (`P2pNode.bindDirect`, `P2pNode.shutdown`,
  `PeerConnection.closeConnection`). Target-specific global configs live in
  `remote-p2p/uniffi/android.toml` (Android cleaner, Java 8 compatibility) and
  `remote-p2p/uniffi/desktop.toml`.
- **Android packaging:** debug builds (and release builds when opted in)
  cross-compile `lobby_p2p_ffi` for `arm64-v8a`, `armeabi-v7a`, and `x86_64`
  with `cargo ndk`, generate Kotlin bindings from the built library, package the
  `.so` files via generated `jniLibs`, and add the JNA AAR plus coroutines
  dependencies.
- **Windows/desktop packaging:** opt-in builds compile the host `lobby_p2p_ffi`
  library, generate Kotlin bindings, stage the native library into Compose
  `appResourcesRootDir` (`<os>-<arch>` target folder), and resolve the DLL/SO
  at runtime from `lobby.p2p.native.dir`, Compose's
  `compose.application.resources.dir`, or the local Cargo build output. The
  UniFFI `libraryOverride` system property is set before first FFI use; when no
  library is bundled the provider reports unavailable and fails closed.
- **Additive diagnostics UI:** shared `RemoteP2pDiagnosticsProvider` and
  `RemoteP2pDiagnosticsSection` compose into the existing diagnostics pages.
  The section renders only when the provider is available, so default builds
  keep the current UI unchanged. Android exposes it from the About → Loopback
  diagnostics page; desktop shows a Direct P2P Settings card only when the
  native library is present.
- **Loopback self-test:** two nodes bind `127.0.0.1:0` with discovery disabled,
  trust each other's Ed25519 identities, establish authenticated direct QUIC
  paths in both directions, verify `isDirect` and remote peer identity, exchange
  authenticated pings, and close cleanly. No relay/TURN/circuit fallback or
  external network access is used.
- **CI validation:** `.github/workflows/branch-ci.yml` validates the unified
  debug APK with native P2P libraries; `.github/workflows/remote-p2p-integration.yml`
  validates the opt-in Linux/Windows desktop tests and resource staging on PRs
  and manual dispatch. Existing default release workflows stay authoritative for
  desktop and iOS compilation.
- **Deferred:** iOS native packaging.

### Phase 8 — public plugin API

- **Standalone API module:** `plugins/remote-connectivity/` (`:plugins:remote-connectivity`)
  provides a pure Kotlin/JVM contract (`RemoteP2P`, `RemotePeerConnection`,
  `RemoteP2pPlugin`, `RemoteP2pPluginRegistry`, `UnavailableRemoteP2P`, and
  typed value/error models) with zero native binaries or Rust dependencies.
- **Security stays in Rust:** the public API exposes no relay/TURN options;
  trust verification, revocation, manifest validation, and fail-closed
  no-relay enforcement remain inside `lobby-p2p-core`.
- **Opt-in native adapters:** `AndroidRemoteP2pPlugin` / `AndroidRemoteP2P` (debug
  builds by default, release with `-Plobby.experimental.remoteP2p=true`) and
  `DesktopRemoteP2pPlugin` / `DesktopRemoteP2P` (with the flag) wrap the
  generated UniFFI bindings. Default release/desktop builds do not depend on
  `:plugins:remote-connectivity`.
- **Tests:** `RemoteP2pPluginRegistryTest` validates versioning, duplicate
  rejection, fail-closed unavailable behavior, and lifecycle contracts;
  `DesktopRemoteP2pPluginTest` exercises pairing, direct ping, single-file
  sharing, download with seeding, bitfield fetch, and revocation over the real
  Rust library.

## Verification

`.github/workflows/remote-p2p.yml` runs formatting, Clippy, and workspace tests
on GitHub Actions. `.github/workflows/branch-ci.yml` runs the unified Android
debug build with native P2P libraries, and
`.github/workflows/remote-p2p-integration.yml` runs the opt-in desktop
integration checks. Core integration tests bind loopback endpoints and verify:

1. trusted peers establish a direct IP path and exchange authenticated pings;
2. untrusted outgoing dials fail locally;
3. untrusted incoming handshakes are rejected;
4. revoking a peer stops existing connection requests and reconnects;
5. dialing a different identity at the same socket address fails;
6. oversized payloads are rejected without breaking the connection;
7. pairing invitations establish mutual trust and are single-use;
8. expired and tampered invitations are rejected;
9. identity, revocations, and consumed invitations survive snapshot restore;
10. trusted peers discover each other over a local Mainline DHT testnet, resolve
    direct addresses, and establish direct connections;
11. untrusted and revoked announced peers are rejected fail closed;
12. relay-bearing announcements are rejected and disabled discovery fails
    closed while explicit direct addresses still work.

## Deferred

- iOS native library packaging and KMP bindings
- Full UI wiring for remote pairing, DHT discovery, file send/receive, and swarm downloads (Phase 7 currently wires only the loopback diagnostics self-test)
