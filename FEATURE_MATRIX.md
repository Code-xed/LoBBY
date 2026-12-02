# LoBBY Feature Specification & Audit Matrix

**Version:** 1.0-alpha  
**Legend:**  
- ✅ **Already implemented** — built and wired in the codebase  
- 🟡 **Partially implemented** — core behavior exists with known scope limits  
- ❌ **Not implemented** — not built yet  
- 🔄 **In development** — implemented/scaffolded and actively maturing  
- ➖ **Not planned** — intentionally out of scope  

---

## 1. Device Discovery
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 1 | mDNS device discovery | ✅ | `_lobby._tcp.` via Android `NsdManager` (`LobbyDiscovery`) |
| 2 | Automatic nearby-device detection | ✅ | Active on Home / Send / Settings |
| 3 | Real-time device list updates | ✅ | Reactive updates on `onServiceFound` / `onServiceLost` |
| 4 | Device online/offline detection | ✅ | Live peer tracking on LAN & P2P |
| 5 | Device name and model identification | ✅ | `LoBBY-${Build.MODEL}` |
| 6 | OS/platform identification | ✅ | `plat` TXT record + `DevicePlatform` enum |
| 7 | Device icon/avatar | ✅ | `DeviceAvatarV2` procedural 5×5 orbital sigil + badges |
| 8 | Signal strength or connection quality indication | 🟡 | Probes Wi-Fi band, standard & Mbps (`wcap`); no live RSSI dBm meter |
| 9 | Discovery without internet | ✅ | Pure local LAN / P2P |
| 10 | Automatic rediscovery after connection loss | ✅ | Re-registers on lifecycle resume / server restart |
| 11 | Duplicate device detection | ✅ | Filters own `deviceId`; keyed by service name |
| 12 | Browser-based device discovery | ❌ | Browsers cannot advertise mDNS; use LAN URL or QR |

## 2. File Sharing
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 13 | Single-file sharing | ✅ | Native picker + Share Sheet |
| 14 | Multiple-file sharing | ✅ | `OpenMultipleDocuments` + `ACTION_SEND_MULTIPLE` |
| 15 | Folder sharing | 🟡 | WebDAV supports folder browsing/downloads; native picker selects files |
| 16 | Large-file support | ✅ | Chunked streaming + AES-GCM encryption |
| 17 | Multiple simultaneous transfers | ✅ | Configurable `maxParallelFiles` & `maxConnections` |
| 18 | Queue-based transfers | ✅ | Per-file chunk `ArrayDeque` scheduler |
| 19 | Mixed file types in one transfer | ✅ | Supported in single session |
| 20 | Original filename preservation | ✅ | Preserved via SAF / All-Files writer |
| 21 | MIME type preservation | ✅ | Sent in signed transfer metadata |
| 22 | File size calculation | ✅ | Displayed pre-send and on receive request |
| 23 | File metadata preservation | 🟡 | Name, size, MIME preserved; filesystem mtime/xattrs not copied |
| 24 | Automatic transfer retry | ✅ | Up to 3 automatic retries per chunk on transient `IOException` |
| 25 | Interrupted transfer recovery | 🟡 | In-session Pause/Resume, chunk retries & receiver tracking; no process-death sender resume |
| 26 | Duplicate filename handling | ✅ | Auto-uniquifies existing filenames on write |
| 27 | Transfer cancellation | ✅ | Signed `/cancel` endpoint + immediate socket teardown |
| 28 | Transfer pause/resume | ✅ | `TransferOperation.pause()` / `resume()` preserving queued chunks |

## 3. Transfer Experience
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 29 | Real-time transfer progress | ✅ | Byte-accurate progress callbacks |
| 30 | Transfer speed indicator | ✅ | Rolling window throughput (`formatSpeed`) |
| 31 | Estimated time remaining | ✅ | Live ETA calculation (`formatDuration`) |
| 32 | Overall transfer progress | ✅ | `ExpressiveProgressBar` (4 styles + iOS frost bar) |
| 33 | Per-file progress | ✅ | Collapsible per-file bars on Home & Send |
| 34 | Background transfers | ✅ | `LobbyServerService` foreground service + worker threads |
| 35 | Transfer notifications | ✅ | Progress & request notifications (`LobbyNotifications`) |
| 36 | Transfer completion notification | ✅ | Triggered on completion |
| 37 | Transfer failure notification | ✅ | Triggered on failure/decline |
| 38 | No artificial speed throttling | ✅ | Hardware/network-bound |
| 39 | Automatic connection management | ✅ | Adaptive concurrency scaling in `NativeTransferClient` |
| 40 | Transfer integrity verification | ✅ | AES-GCM authentication tag per chunk with AAD |
| 41 | Concurrent transfer optimization | ✅ | Saved per-peer/direction `PairBenchmark` tuning |

## 4. Receiving Experience
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 42 | Incoming transfer notification | ✅ | Notification + foreground `IncomingSheet` |
| 43 | Accept/reject requests | ✅ | `decideTransferLocally` |
| 44 | Sender identification | ✅ | Verified P-256 identity + sender avatar/sigil |
| 45 | File preview before acceptance | 🟡 | Filename, count, size, MIME in `IncomingSheet`; no pre-accept thumbnails |
| 46 | Multiple-file acceptance | ✅ | Batch approval per transfer session |
| 47 | Automatic acceptance | ✅ | `receiveWithoutConfirmation` option |
| 48 | Trusted-device auto-acceptance | ✅ | `autoAcceptTrusted` option |
| 49 | Configurable receiving permissions | ✅ | Settings → Sharing |
| 50 | Receiving while app is backgrounded | ✅ | `LobbyServerService` |
| 51 | Received-files inbox | ✅ | Unseen indicator + History view |
| 52 | Transfer history | ✅ | `HistoryScreen` with All / Received / Sent filters |
| 53 | Open received file | ✅ | `FileProvider` intent |
| 54 | Share received file again | ✅ | Android Share Sheet intent |

## 5. Security & Identity
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 55 | Persistent device identity | ✅ | Android Keystore P-256 keypair |
| 56 | Cryptographic device identity | ✅ | `SHA-256` fingerprint ID |
| 57 | Device pairing | ✅ | Signed pairing request/approval flow |
| 58 | Verification code | ✅ | 6-digit ECDH-derived code |
| 59 | Authenticated transfer requests | ✅ | ECDSA signatures |
| 60 | Authenticated transfer sessions | ✅ | Ephemeral ECDH + AES-GCM session key |
| 61 | Trusted-device management | ✅ | View/rename paired devices |
| 62 | Revoke device trust | ✅ | Single or revoke-all |
| 63 | Per-device permissions | 🟡 | Trusted vs untrusted status; no per-device folder ACLs |
| 64 | Secure session expiration | ✅ | Ephemeral keys + timestamp bounds |
| 65 | Transfer integrity checks | ✅ | Authenticated AES-GCM chunks |
| 66 | Protection against unauthorized uploads | 🟡 | Native API rejects unsigned/unapproved requests; WebDAV safeguarded off by default |
| 67 | Replay protection | ✅ | ±300 s / ±120 s timestamp checks + nonces + per-chunk AAD |

## 6. Networking & Connectivity
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 68 | Existing LAN connectivity | ✅ | HTTP on port `8765` |
| 69 | HTTP-based transfer | ✅ | NanoHTTPD + `HttpURLConnection` |
| 70 | Wi-Fi-only operation | ✅ | No cellular relay required |
| 71 | Ethernet support | 🟡 | Works over LAN IPv4 `eth*` interfaces; `wcap` probes Wi-Fi radio only |
| 72 | Wi-Fi Direct | 🔄 | Switchable 5 GHz `WifiDirectManager` (`GROUP_OWNER_BAND_5GHZ`) |
| 73 | Wi-Fi Aware | ❌ | Not implemented |
| 74 | Automatic transport selection | 🟡 | `LAN Wi-Fi` / `Wi-Fi Direct 5G` switch + 2.4 → 5 GHz link advisor |
| 75 | Connection fallback | ✅ | One-tap "Use WebDAV mode instead" fallback |
| 76 | IPv4 support | ✅ | Primary transport |
| 77 | IPv6 support | 🟡 | Bracket formatting supported; `lanIp()` prioritizes IPv4 |
| 78 | Network-change detection | 🟡 | `ON_RESUME` re-probe; no active `NetworkCallback` auto-migration |
| 79 | Reconnection after network switching | 🟡 | Chunk retries handle brief glitches; IP changes require re-discovery |
| 80 | Router client-isolation handling | 🟡 | Wi-Fi Direct bypasses AP isolation; no internet relay |
| 81 | No internet dependency | ✅ | 100% local |
| 82 | No cloud dependency | ✅ | Zero analytics or external servers |

## 7. Cross-Platform Interoperability
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 83 | Android client | ✅ | Full native + UI implementation |
| 84 | iOS client | 🔄 | `:shared` compiles for `iosX64/iosArm64/iosSimulatorArm64`; ports are stubs |
| 85 | Windows client | 🔄 | `:desktopApp` JVM scaffold exists; ports are stubs |
| 86 | Linux client | 🔄 | `:desktopApp` JVM scaffold exists; ports are stubs |
| 87 | macOS client | 🔄 | `:desktopApp` JVM scaffold exists; ports are stubs |
| 88 | Browser-based receiving | ✅ | `WebDAV-UI` (safeguarded behind WebDAV toggle) |
| 89 | Browser-based sending | ✅ | `WebDAV-UI` + `PUT` compatibility |
| 90 | Android ↔ iOS | ❌ | Pending iOS native backend |
| 91–93 | Android ↔ Windows / Linux / macOS | 🟡 | Works via WebDAV browser UI; native pending `:desktopApp` backend |
| 94–99 | iOS ↔ Desktop / Desktop ↔ Desktop | ❌ | Pending native iOS & Desktop backends |
| 100 | Platform-independent device identity | ✅ | `PlatformContracts` + `DeviceIdentity` |
| 101 | Platform-independent transfer protocol | ✅ | HTTP + ECDSA/ECDH/AES-GCM |

## 8. Native OS Integration
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 102 | Android Share Sheet | ✅ | Receiving shared content |
| 103 | Android `ACTION_SEND` | ✅ | Single file |
| 104 | Android `ACTION_SEND_MULTIPLE` | ✅ | Multi-file |
| 105 | Android cold-launch intent handling | ✅ | Routes straight to `Send` with queued files |
| 106 | Android background service | ✅ | `LobbyServerService` (`connectedDevice` FGS) |
| 107 | Android notifications | ✅ | `LobbyNotifications` |
| 108 | Android native file picker | ✅ | SAF + All-Files browser (`Downloads/LobbyShare` default) |
| 109–114 | iOS / Windows / macOS / Linux OS integrations | ❌ | Pending platform backends |

## 9. Additional Sharing Features
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 115 | Text sharing | ❌ | Not implemented |
| 116 | Link sharing | ❌ | Not implemented |
| 117 | Clipboard sharing | ❌ | Not implemented |
| 118 | Image sharing | ✅ | Via file picker / Share Sheet |
| 119 | Contact sharing | ❌ | Not implemented |
| 120 | QR-based connection | ✅ | LAN WebDAV URL QR dialog |
| 121 | Manual IP connection | ❌ | Not implemented for native transfers |
| 122 | Browser fallback | ✅ | One-tap WebDAV safeguard override + QR |
| 123 | Nearby device QR pairing | ❌ | Uses 6-digit pairing verification code instead |
| 124 | Multiple-device broadcasting | ➖ | Single-recipient per transfer by design |

## 10. UI/UX
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 125 | Nearby-device dashboard | ✅ | Home with **Pond Radar** & **Circuit Flash** |
| 126 | Turn LoBBY on/off | ✅ | Primary pill + Discovery settings mirror |
| 127 | Native device selection | ✅ | Radar tap + accessible List view |
| 128 | Dedicated sending screen | ✅ | `SendScreen` with droplet handoff & live controls |
| 129 | Dedicated receiving screen | ✅ | `IncomingSheet` + Home live incoming cards |
| 130 | File previews | 🟡 | MIME `FilePreviewStack`; no image/video thumbnails |
| 131 | Transfer animations | ✅ | Water droplet arc, wobbly ripples, squiggly avatar rings |
| 132 | Haptic feedback | ✅ | Explicit-amplitude waveforms, intensity & category toggles |
| 133 | Sound effects | ✅ | `SoundPool` + authored `.wav` clips + per-event toggles |
| 134 | Device management screen | ✅ | Settings → Sharing |
| 135 | Transfer history screen | ✅ | `HistoryScreen` (All / Received / Sent) |
| 136 | Customizable device name | ❌ | Advertises `LoBBY-${Build.MODEL}` |
| 137 | Customizable receiving location | ✅ | SAF, All Files, and independent WebDAV serve folder |
| 138 | Dark/light theme | ✅ | Light / Dark / System + Material You + **Obsidian** & **iOS Frosted Glass** packs |
| 139 | Accessibility support | 🟡 | Content descriptions & non-spatial List view; full TalkBack pass pending |
| 140 | Consistent platform-native experience | ✅ | Compose Multiplatform + standardized theme packs |

## 11. Developer & Community
| # | Feature | Status | Notes |
| :---: | :--- | :---: | :--- |
| 141 | Public protocol specification | ✅ | `NETWORK_ARCHITECTURE.md` |
| 142 | Documented HTTP API | ✅ | `NETWORK_ARCHITECTURE.md` & `IMPLEMENTATION_STATUS.md` |
| 143 | Open-source client | ✅ | Apache License 2.0 (`LICENSE`) |
| 144 | Third-party client compatibility | 🟡 | WebDAV / HTTP `PUT` + `/api/files` works from any browser/client; native API is documented |
| 145 | Backward-compatible protocol versions | ✅ | Versioned `/api/lobby/v1/` path + optional defaulted TXT/JSON fields (`plat`, `wcap`, `dir`) |
| 146 | Automated compatibility tests | 🟡 | `SharedContractsTest`, `SharedFormattingTest`, `LobbyNavigatorTest` + in-app `LoopbackSelfTest` |
| 147 | Transfer benchmarking | ✅ | Signed HTTP benchmark + real-file benchmark + saved `PairBenchmark` store |
| 148 | Security documentation | ✅ | `NETWORK_ARCHITECTURE.md`, `README.md`, and in-app Privacy/Licenses screen |
| 149 | Plugin/extension architecture | ➖ | Pluggable custom `WebDAV-UI` website folder supported; native plugin SDK out of scope |
| 150 | Public SDK | ❌ | `:shared` contracts & protocol are open-source, no published Maven/Swift SDK artifact |
