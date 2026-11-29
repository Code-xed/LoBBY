import path from 'node:path'
import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'

/**
 * LocalBridge serves the site from Android assets/folder, so MIME types depend on the
 * storage provider. Classic (non-module) scripts load even when the server guesses
 * the type wrong, so the bundle is emitted as one plain deferred script.
 */
function classicScript(): Plugin {
  return {
    name: 'localbridge-classic-script',
    enforce: 'post',
    transformIndexHtml: {
      order: 'post',
      handler(html) {
        return html.replace(/<script type="module" crossorigin src=/g, '<script defer src=')
      },
    },
  }
}

const interfaceName = process.env.VITE_INTERFACE?.trim() || 'default'
const interfaceRoot = path.resolve(__dirname, 'src/interfaces', interfaceName)
const outDir = path.resolve(__dirname, '../app/src/main/assets/webdav', interfaceName)

// `yarn dev` can talk to a real phone: LB_TARGET=http://192.168.1.20:8765 yarn dev
const target = process.env.LB_TARGET
const proxy = target
  ? { '/api': target, '/files': { target, changeOrigin: true } }
  : undefined

export default defineConfig({
  root: interfaceRoot,
  publicDir: path.resolve(__dirname, 'public'),
  base: './',
  css: { postcss: __dirname },
  plugins: [react(), classicScript()],
  build: {
    outDir,
    emptyOutDir: true,
    target: 'es2019',
    sourcemap: false,
    cssCodeSplit: false,
    modulePreload: false,
    chunkSizeWarningLimit: 900,
    rollupOptions: { output: { format: 'iife', inlineDynamicImports: true } },
  },
  server: { proxy },
})
