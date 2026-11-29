// Low-level HTTP helpers shared by the API modules. Nothing here knows about the UI.

export type ErrorKind = 'network' | 'http' | 'invalid' | 'aborted'

export class ApiError extends Error {
  kind: ErrorKind
  status: number
  constructor(kind: ErrorKind, message: string, status = 0) {
    super(message)
    this.name = 'ApiError'
    this.kind = kind
    this.status = status
  }
}

export const DEFAULT_SHARE_PATH = '/files'
const SHARE_KEY = 'localbridge.sharePath'

export function normalizeSharePath(value: string): string {
  let s = value.trim() || DEFAULT_SHARE_PATH
  if (!s.startsWith('/')) s = '/' + s
  s = s.replace(/\/+$/, '')
  return s || DEFAULT_SHARE_PATH
}

/** The server's file path is configurable in the Android app and is not exposed over HTTP. */
export function getSharePath(): string {
  try {
    const v = localStorage.getItem(SHARE_KEY)
    return v ? normalizeSharePath(v) : DEFAULT_SHARE_PATH
  } catch {
    return DEFAULT_SHARE_PATH
  }
}

export function setSharePath(value: string): string {
  const n = normalizeSharePath(value)
  try { localStorage.setItem(SHARE_KEY, n) } catch { /* private mode */ }
  return n
}

export function encodePath(path: string): string {
  return path.split('/').filter(Boolean).map(encodeURIComponent).join('/')
}

export const NETWORK_MESSAGE =
  "Can't reach LocalBridge. Check that sharing is running and this device is on the same Wi-Fi."

export async function http(url: string, init?: RequestInit): Promise<Response> {
  let res: Response
  try {
    res = await fetch(url, init)
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw new ApiError('aborted', 'Canceled')
    throw new ApiError('network', NETWORK_MESSAGE)
  }
  if (!res.ok) {
    let detail = ''
    try { detail = (await res.text()).slice(0, 200) } catch { /* ignore */ }
    if (/^\s*</.test(detail)) detail = ''
    throw new ApiError('http', detail || `The server answered ${res.status}.`, res.status)
  }
  return res
}

export function describeError(e: unknown): string {
  if (e instanceof ApiError) return e.message
  if (e instanceof Error) return e.message
  return 'Something went wrong.'
}
