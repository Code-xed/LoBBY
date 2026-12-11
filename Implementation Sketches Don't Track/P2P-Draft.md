Experimental: Relay-Free Internet P2P

Implement an isolated experimental networking module for LoBBY that investigates direct device-to-device file transfer over the public internet, with no TURN servers, no relay servers, and no mandatory central transfer infrastructure.

Objective

Achieve the highest possible direct P2P connectivity across different networks, dynamic public IPs, CGNAT and restrictive NAT configurations, without relying on manually configured port forwarding or static public IP addresses.

This is a research experiment. Do not promise universal connectivity.

1. Architecture

Create an independent transport implementation with:

- WebRTC DataChannels and ICE connectivity.
- STUN-based public endpoint discovery.
- IPv6-first connectivity when globally reachable.
- IPv4 UDP hole-punching through standard ICE mechanisms.
- Support for host, server-reflexive and peer-reflexive candidates.
- ICE connectivity checks and nomination.
- ICE restarts when network connectivity or IP addresses change.

Do not configure TURN candidates or silently introduce relay-based transport.

2. Signalling independence

Investigate serverless connection negotiation through:

- QR-encoded SDP offers and answers.
- Copyable connection descriptions.
- Manual exchange of ICE candidates.
- Other out-of-band signalling mechanisms.

Clearly document the limitations of exchanging connection information manually, particularly ICE candidate timing and network changes.

STUN may be used for endpoint discovery, but do not mistake STUN for a signalling service.

3. Experimental transport module

Keep the implementation isolated:

"experimental/direct-p2p/"

Define a transport interface independent of LoBBY's existing local networking implementation.

The experiment must not modify or break:

- Existing mDNS discovery.
- Local file transfers.
- Existing ECDH pairing and encryption.
- Existing chunked transfer implementation.
- Existing pause/resume functionality.
- Current UI and navigation.

Reuse existing security and transfer components where technically appropriate. Do not duplicate existing functionality.

4. Network adaptability

Investigate and document:

- IPv4 versus IPv6 connectivity.
- Symmetric and endpoint-independent NAT behaviour.
- CGNAT scenarios.
- UDP-blocked networks.
- Network changes during an active session.
- Mobile network restrictions.
- Firewall restrictions.
- Direct connectivity failure conditions.

Do not implement proprietary or speculative NAT-bypass techniques. Use documented networking protocols and platform-supported APIs.

5. Security requirements

- Authenticate peers before accepting transfers.
- Preserve authenticated key exchange.
- Encrypt transferred data.
- Validate received chunks and file integrity.
- Reject malformed signalling data.
- Expire experimental pairing sessions.
- Never expose unnecessary network information in logs.

6. Testing

Create a network compatibility test matrix.

Test direct connectivity across:

- Same LAN.
- Different Wi-Fi networks.
- Wi-Fi to mobile data.
- Mobile data to mobile data.
- IPv4-only networks.
- IPv6-capable networks.
- CGNAT environments.
- Restrictive UDP environments.

Record connection success, connection establishment time, selected ICE candidate pair, transport type and failure reason.

Never claim a network configuration is supported without actual testing.

7. Experimental UI

Add a clearly labelled Experimental Direct P2P section.

Display:

- Connection state.
- Selected address family (IPv4/IPv6).
- Candidate pair type.
- ICE connection status.
- Transfer speed.
- Transfer progress.
- Failure reason.

Clearly distinguish direct connectivity from unavailable connectivity.

Do not display a fake successful connection when direct negotiation fails.

8. Engineering constraints

- No TURN.
- No relay fallback.
- No mandatory backend.
- No permanent user accounts.
- No modifications to existing production networking.
- No unnecessary dependencies.
- No hardcoded STUN credentials.
- No breaking changes to existing modules.

Before implementation, inspect the existing repository and identify reusable networking, cryptographic and transfer components.

Produce an architecture proposal, implementation plan, and list of technical limitations before modifying files.

Success criterion: Demonstrate a working direct Internet P2P transfer between two devices on independently connected networks, without any relay carrying file traffic.

The experiment must explicitly report when direct connectivity is impossible rather than attempting to conceal that limitation.
