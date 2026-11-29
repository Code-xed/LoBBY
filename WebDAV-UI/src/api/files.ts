// Maps the LocalBridge server's file routes:
//   GET    /api/files?path=a/b      -> [{ name, size, directory }]
//   GET    {share}/a/b/file         -> file bytes
//   DELETE {share}/a/b/file         -> 204
// Upload (PUT) lives in transfers.ts because it reports progress.
import { ApiError, encodePath, getSharePath, http, normalizeSharePath } from './client'

export interface Entry {
  name: string
  size: number
  directory: boolean
  /** Path relative to the shared root, e.g. "Photos/trip.jpg". */
  path: string
}

export const joinPath = (dir: string, name: string) => (dir ? `${dir}/${name}` : name)
export const parentPath = (path: string) => path.split('/').slice(0, -1).join('/')

interface RawEntry { name: unknown; size: unknown; directory: unknown }
const isRaw = (v: unknown): v is RawEntry => typeof v === 'object' && v !== null && 'name' in v

export async function listDirectory(path: string, signal?: AbortSignal): Promise<Entry[]> {
  const res = await http(`/api/files?path=${encodeURIComponent(path)}`, { signal, cache: 'no-store' })
  let data: unknown
  try {
    data = await res.json()
  } catch {
    throw new ApiError('invalid', "The server sent a reply this page can't read.")
  }
  if (!Array.isArray(data)) throw new ApiError('invalid', "The server sent a reply this page can't read.")
  return data
    .filter(isRaw)
    .map((r) => {
      const name = String(r.name)
      return { name, size: Number(r.size) || 0, directory: r.directory === true, path: joinPath(path, name) }
    })
    .filter((e) => e.name)
    .sort((a, b) => Number(b.directory) - Number(a.directory) || a.name.localeCompare(b.name, undefined, { numeric: true, sensitivity: 'base' }))
}

export function fileUrl(path: string): string {
  return `${getSharePath()}/${encodePath(path)}`
}

export async function deleteEntry(path: string): Promise<void> {
  await http(fileUrl(path), { method: 'DELETE' })
}

/** True when the given share path answers with a folder listing. */
export async function checkSharePath(sharePath: string): Promise<boolean> {
  try {
    const res = await fetch(`${normalizeSharePath(sharePath)}/`, { cache: 'no-store' })
    if (!res.ok) return false
    return Array.isArray(await res.json())
  } catch {
    return false
  }
}
