# LoBBY Remote P2P (experimental)

This directory contains the first Rust slice of the relay-free LoBBY Remote P2P
engine described in `Implementation Sketches Don't Track/P2P-DRAFT.md`.

## Crates

- **`lobby-p2p-core`** — direct-only Iroh/QUIC endpoint, Syncthing-style trust
  allowlist enforced through Iroh endpoint hooks, framed application protocol
  over bidirectional QUIC streams, and loopback integration tests.
- **`lobby-p2p-ffi`** — UniFFI wrapper (`P2pNode`, `PeerConnection`,
  `DirectEndpointAddress`, `PingResult`, `FfiError`) plus an `uniffi-bindgen`
  binary for generating Kotlin/Swift bindings in later integration phases.

## Current slice (Phase 1)

- All Iroh relay transports, address lookups, and port mapping are disabled:
  `RelayMode::Disabled`, `clear_relay_transports()`, `clear_address_lookup()`,
  `AddrFilter::ip_only()`, and `PortmapperConfig::Disabled`.
- Peers dial by Ed25519 endpoint identity plus out-of-band direct UDP socket
  addresses. No DHT, peer exchange, or NAT traversal is implemented yet.
- `EndpointHooks::before_connect` rejects outgoing dials to peers outside the
  allowlist and to any ALPN other than `lobby-p2p/1`.
- `EndpointHooks::after_handshake` validates the remote endpoint identity from
  the TLS handshake against the allowlist, rejecting untrusted peers before an
  application session is exposed. The same allowlist is rechecked by the
  accept loop and request handler so revocation also stops existing sessions.
- Application protocol frames carry magic, version, kind, and bounded payload
  length (`64 KiB` max). This slice implements authenticated ping/pong.

File transfer, pairing/invitation UX, DHT discovery, hole punching, and
Android/Desktop/iOS integration are intentionally deferred to later phases.

## Local commands (CI is authoritative)

```sh
cd remote-p2p
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
```

GitHub Actions runs these checks in `.github/workflows/remote-p2p.yml` for
changes under `remote-p2p/**`.
