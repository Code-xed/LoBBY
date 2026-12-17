import fs from 'node:fs'
import path from 'node:path'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const projectRoot = path.resolve(__dirname, '..')
const interfacesDir = path.resolve(projectRoot, 'src/interfaces')
const assetsWebdavDir = path.resolve(projectRoot, '../app/src/main/assets/webdav')

function formatDisplayName(id) {
  if (id === 'default') return 'Default'
  return id
    .split(/[-_]+/)
    .filter(Boolean)
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(' ')
}

if (!fs.existsSync(interfacesDir)) {
  throw new Error(`Interfaces directory not found: ${interfacesDir}`)
}

const discovered = fs
  .readdirSync(interfacesDir, { withFileTypes: true })
  .filter((entry) => entry.isDirectory() && fs.existsSync(path.join(interfacesDir, entry.name, 'index.html')))
  .map((entry) => entry.name)
  .sort((a, b) => {
    if (a === 'default') return -1
    if (b === 'default') return 1
    return a.localeCompare(b)
  })

if (discovered.length === 0) {
  throw new Error(`No interface directories with index.html found in ${interfacesDir}`)
}

// Remove stale builds so deleted interfaces are never left behind in APK assets.
fs.rmSync(assetsWebdavDir, { recursive: true, force: true })
fs.mkdirSync(assetsWebdavDir, { recursive: true })

// Invoke Vite's JS entry through the current Node binary so the same command
// works on Linux and Windows (the .bin shims are .cmd files on Windows and
// cannot be spawned with execFileSync).
const viteEntry = path.resolve(projectRoot, 'node_modules/vite/bin/vite.js')
const built = []

for (const name of discovered) {
  console.log(`Building WebDAV interface "${name}"...`)
  execFileSync(process.execPath, [viteEntry, 'build'], {
    cwd: projectRoot,
    stdio: 'inherit',
    env: { ...process.env, VITE_INTERFACE: name },
  })
  const builtIndex = path.join(assetsWebdavDir, name, 'index.html')
  if (fs.existsSync(builtIndex)) {
    built.push({ id: name, name: formatDisplayName(name) })
  }
}

const manifestPath = path.join(assetsWebdavDir, 'interfaces.json')
fs.writeFileSync(manifestPath, JSON.stringify(built, null, 2) + '\n', 'utf8')
console.log(`Generated ${manifestPath} with ${built.length} interface(s): ${built.map((i) => i.id).join(', ')}`)
