# LocalBridge Web

Static file-sharing interface for LocalBridge. React 18 + TypeScript + Vite 5 + Tailwind CSS 3.4 + lucide icons.
Nothing here is Rust-based (no SWC, no Lightning CSS, no Tailwind 4), so it builds on Termux.

## Build (Termux)

```sh
pkg install nodejs-lts yarn
cd localbridge-web
yarn install
yarn build          # output: dist/
```

`package.json` maps `esbuild` to `esbuild-wasm`, because Android has no official esbuild binary.
If Rollup reports a missing native module, add `"rollup": "npm:@rollup/wasm-node"` to `resolutions`
and run `yarn install` again.

Other commands: `yarn typecheck`, and `LB_TARGET=http://PHONE_IP:8765 yarn dev` to develop against a running phone.

## Deploy into LocalBridge

1. Copy **everything inside `dist/`** (not the folder itself) to a folder on the phone.
   `index.html` must sit at that folder's root; `assets/` and `favicon.svg` go beside it.
2. In LocalBridge, stop sharing, tap **Choose website folder**, pick that folder, start sharing.
3. Open `http://PHONE_IP:8765/` from any device.

All asset paths are relative and navigation uses `#/folder/path`, so refreshing never needs server support.
The bundle is emitted as one classic script so it still loads if the storage provider reports a wrong MIME type.

## Settings

- **File share path** must equal "File share URL path" in the app (default `/files`). The server does not
  publish it, so it is stored in this browser. The page warns when nothing answers at that path.

## Server routes used (unchanged server)

| Action | Request |
| --- | --- |
| List folder | `GET /api/files?path=a/b` returns `[{name,size,directory}]` |
| Download / preview | `GET {share}/a/b/file` |
| Upload | `PUT {share}/a/b/name` (XHR, real progress; replaces same-named files) |
| Delete | `DELETE {share}/a/b/name` |

## Not offered, because the server has no route for it

- **New folder and rename**: no endpoint exists, so the buttons are not shown.
- **Modified dates**: the listing returns only name, size and folder flag.
- **Folder download or upload**: files only.
- **Resumable transfers**: none; Retry restarts the file.
- **Cancel after the last byte is sent**: the server is already saving; the row shows "Saving…".
- **Thumbnails**: there is no thumbnail route, so images up to 6 MB load as-is.
- **Video and audio seeking on iPhone Safari** needs HTTP Range support, which the server does not send.
  Preview may fail on iOS and then offers Download instead.
- Downloads over 64 MB are handed to the browser (no in-page progress, to avoid holding them in memory).
- Upload to a folder: the folder must exist; the server replaces same-named files, so the page asks first.
