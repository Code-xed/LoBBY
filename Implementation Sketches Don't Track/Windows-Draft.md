LoBBY — Windows Native Desktop Port

Repository: https://github.com/Code-xed/LoBBY

Build the initial Windows desktop application for LoBBY.

First: Inspect the existing codebase

Identify:

- Existing Kotlin Multiplatform / Compose Multiplatform architecture.
- Shared networking and transfer modules.
- Existing desktop scaffolding.
- Device discovery and pairing implementation.
- Cryptography and file-transfer infrastructure.
- Existing Windows-specific code, if any.

Reuse existing implementations wherever possible.

Objective

Create a proper Windows desktop client that communicates with the existing LoBBY Android application.

It should feel like a native Windows application, not a website or browser wrapper.

Core functionality

Implement these features:

1. Device discovery on the local network.
2. Device pairing and verification.
3. Sending files from Windows to Android.
4. Receiving files from Android to Windows.
5. Transfer progress and notifications.
6. Multiple-file transfers.
7. Pause, resume, retry and cancellation wherever supported by the shared protocol.
8. Connection status and device information.

UI direction

Use Compose Multiplatform Desktop if compatible with the existing architecture.

Design a polished Windows-oriented interface:

- Clean device radar/discovery screen.
- Nearby devices list.
- Drag-and-drop file sharing.
- Send and receive transfer views.
- Transfer history.
- Settings.
- Native-feeling dialogs and notifications.

Keep the existing LoBBY visual identity. Do not redesign the Android application.

Architecture requirements

- Reuse shared networking, cryptography, pairing and transfer code.
- Implement Windows-specific functionality behind platform abstractions.
- Preserve protocol compatibility with Android.
- Use Windows-native APIs where appropriate.
- Avoid duplicating networking implementations.
- Do not introduce a backend or cloud dependency.
- Do not break existing Android functionality.

Scope restrictions

For this first milestone:

- Windows only.
- Local network transfers only.
- No Internet P2P implementation.
- No AirDrop or Quick Share reverse engineering.
- No clipboard sharing.
- No text sharing.
- No unrelated refactoring.

Execution

Do not stop at an architecture proposal.

Implement the actual Windows desktop application, connect it to the existing Android implementation, and build it.

Test:

- Windows application compilation.
- Android-to-Windows discovery.
- Windows-to-Android discovery.
- Bidirectional file transfers.
- Pairing and security.
- Large-file transfer behaviour.

If an existing shared component cannot work on Windows, explain the precise blocker and implement the smallest appropriate Windows-specific adapter.

Do not fake working functionality or claim untested features are complete.

Priority: Get one real Android ↔ Windows file transfer working before polishing the interface.
