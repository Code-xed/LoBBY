# Third-party notices

LoBBY uses the following direct runtime dependencies. Each component remains
subject to its own license; the Apache-2.0 license for LoBBY does not replace
or relicense these components. Where a component is offered under multiple
licenses, any one of the listed alternatives may be used.

## Kotlin, Compose, Android, and desktop libraries

| Component | Version | License | Project |
|---|---:|---|---|
| Kotlin standard library | 2.0.21 | Apache-2.0 | https://kotlinlang.org |
| kotlinx.coroutines (core and Swing) | 1.9.0 | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| Compose Multiplatform (Runtime, Foundation, Material 3, Resources, Desktop) | 1.7.3 | Apache-2.0 | https://github.com/JetBrains/compose-multiplatform |
| Compose Phosphor Icons | 1.0.0 | MIT | https://github.com/adamglin0/compose-phosphor-icon |
| AndroidX Core KTX | 1.15.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/core |
| AndroidX DocumentFile | 1.0.1 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/documentfile |
| AndroidX Activity Compose | 1.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/activity |
| Jetpack Compose UI and Material 3 | Compose BOM 2025.01.00 | Apache-2.0 | https://developer.android.com/jetpack/compose |
| jmDNS | 3.5.9 | Apache-2.0 | https://github.com/jmdns/jmdns |
| org.json | 20240303 | Public Domain | https://github.com/stleary/JSON-java |
| NanoHTTPD | 2.3.1 | BSD-3-Clause | https://github.com/NanoHttpd/nanohttpd |
| ZXing Core | 3.5.3 | Apache-2.0 | https://github.com/zxing/zxing |
| JNA (Java Native Access) | 5.15.0 | Apache-2.0 OR LGPL-2.1-or-later | https://github.com/java-native-access/jna |

## Native Direct P2P (Rust)

These crates are compiled into the bundled Android and desktop Direct P2P
native libraries (`liblobby_p2p_ffi`). Versions are the direct requirements
declared in `remote-p2p/Cargo.toml`; Cargo resolves compatible patch/minor
releases within those requirements at build time.

| Crate | Version requirement | License | Project |
|---|---:|---|---|
| blake3 | 1.8 | CC0-1.0 OR Apache-2.0 OR Apache-2.0 WITH LLVM-exception | https://github.com/BLAKE3-team/BLAKE3 |
| chacha20poly1305 | 0.10 | Apache-2.0 OR MIT | https://github.com/RustCrypto/AEADs/tree/master/chacha20poly1305 |
| iroh | =1.0.0 | MIT OR Apache-2.0 | https://github.com/n0-computer/iroh |
| iroh-dns | 1.0 | MIT OR Apache-2.0 | https://github.com/n0-computer/iroh |
| n0-future | 0.3 | MIT OR Apache-2.0 | https://github.com/n0-computer/n0-future |
| n0-mainline | 0.7 | MIT OR Apache-2.0 | https://github.com/n0-computer/n0-mainline |
| thiserror | 2.0 | MIT OR Apache-2.0 | https://github.com/dtolnay/thiserror |
| tokio | 1.44 | MIT | https://github.com/tokio-rs/tokio |
| uniffi | =0.33.0 | MPL-2.0 | https://github.com/mozilla/uniffi-rs |

## Bundled WebDAV/browser UI

The offline WebDAV/browser interface is compiled from `WebDAV-UI/` and bundled
into the Android and desktop packages.

| Component | Version | License | Project |
|---|---:|---|---|
| React | ^18.3.1 | MIT | https://react.dev |
| React DOM | ^18.3.1 | MIT | https://react.dev |
| Lucide React | ^0.460.0 | ISC | https://github.com/lucide-icons/lucide |

Build-time tooling in `WebDAV-UI/package.json` (such as Vite, TypeScript,
Tailwind CSS, PostCSS, Autoprefixer, esbuild, and React type packages) is not
listed as a separate runtime component.

## Bundled runtime components

Desktop packages built with Compose Desktop also bundle a Java runtime image
and native Compose/Skiko runtime libraries (Skiko is Apache-2.0:
https://github.com/JetBrains/skiko). The Java runtime is redistributed under
the OpenJDK GPLv2-with-Classpath-Exception terms. Their applicable license and
notice files must be retained when redistributing those packages.

## License texts

- Apache License 2.0: https://www.apache.org/licenses/LICENSE-2.0
- Apache-2.0 WITH LLVM exception: https://spdx.org/licenses/LLVM-exception.html
- BSD 3-Clause License: https://opensource.org/license/bsd-3-clause/
- MIT License: https://opensource.org/license/mit/
- ISC License: https://opensource.org/license/isc-license-txt/
- Mozilla Public License 2.0: https://www.mozilla.org/en-US/MPL/2.0/
- Creative Commons CC0 1.0 Universal: https://creativecommons.org/publicdomain/zero/1.0/
- GNU Lesser General Public License 2.1: https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html
- JSON-java Public Domain notice: https://github.com/stleary/JSON-java/blob/master/LICENSE

## Scope

This list covers direct runtime dependencies declared by the Android app,
shared KMP module, desktop app, remote connectivity plugin, Rust native P2P
workspace, and bundled WebDAV UI. Gradle, Cargo, Yarn/npm, and Compose Desktop
may resolve or bundle additional transitive dependencies. Their applicable
license and notice files must also be retained when redistributing a component.
This list is not a generated, exhaustive license report for every resolved
artifact in a particular APK, MSI, DEB, or RPM package.

LoBBY's original source code and project documentation are licensed under
Apache-2.0. See `LICENSE` and `NOTICE` in the repository root.
