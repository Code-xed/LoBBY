# LoBBY WebDAV UIs

Static, offline-bundled file-sharing web interfaces for **LoBBY** (LocalBridge), built with React 18, TypeScript, Vite 5, Tailwind CSS 3.4, and Lucide icons.

## Structure

All WebDAV interfaces live in a single Vite project under `src/interfaces/`:

```text
WebDAV-UI/
+-- package.json
+-- vite.config.ts
+-- scripts/
|   +-- build-interfaces.mjs   # Discovers & builds all interfaces + interfaces.json
+-- src/
    +-- api/                   # Shared HTTP/WebDAV client & transfer queue
    +-- components/            # Shared UI components
    +-- lib/                   # Shared formatting, theme, and file type helpers
    +-- interfaces/
        +-- default/           # Default WebDAV UI (index.html, main.tsx, App.tsx, index.css)
        +-- <new-interface>/   # Add a folder with index.html to register a new UI
```

## Adding a New Interface

1. Create a new directory under `src/interfaces/<name>/` containing at least `index.html`, `main.tsx`, and `App.tsx`.
2. Reuse the shared backend modules from `../../api/`, `../../components/`, and `../../lib/`.
3. Push to `main`—GitHub Actions automatically discovers every directory under `src/interfaces/` that has an `index.html`, builds it with `base: './'`, outputs to `app/src/main/assets/webdav/<name>/`, and regenerates `app/src/main/assets/webdav/interfaces.json`.
4. Deleting an interface directory automatically removes its stale build from the next APK.

## Local Development / Build

```sh
cd WebDAV-UI
yarn install
node scripts/build-interfaces.mjs   # Builds all interfaces into ../app/src/main/assets/webdav/
```

Other commands:
- `VITE_INTERFACE=default yarn dev` (or `LB_TARGET=http://PHONE_IP:8765 yarn dev`) to develop against a running phone.
- `yarn typecheck` to run TypeScript checks.

## Android Runtime Integration

- LoBBY reads `assets/webdav/interfaces.json` dynamically at runtime (no hardcoded interface list).
- Discovered interfaces appear in **Settings → Storage & website setup → WebDAV UI interface**, persist across restarts, and fall back to `default` if unavailable.
- The selected interface is served by `LocalBridgeServer` over HTTP and can also be opened directly inside the app via **Open WebDAV UI in WebView**.

## Server Routes Used

| Action | Request |
| --- | --- |
| List folder | `GET /api/files?path=a/b` |
| Download / preview | `GET {share}/a/b/file` (supports single `Range` requests) |
| Upload | `PUT {share}/a/b/name` |
| Delete | `DELETE {share}/a/b/name` |
