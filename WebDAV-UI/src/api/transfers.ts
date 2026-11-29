// Transfer queue. Progress comes from real XHR upload events and fetch stream reads.
import { useSyncExternalStore } from 'react'
import { ApiError, NETWORK_MESSAGE, describeError, encodePath, getSharePath } from './client'
import { fileUrl, joinPath, type Entry } from './files'

export type TransferKind = 'upload' | 'download'
export type TransferStatus = 'queued' | 'active' | 'finalizing' | 'done' | 'failed' | 'canceled'

export interface Transfer {
  id: string
  kind: TransferKind
  name: string
  path: string
  dir: string
  total: number
  loaded: number
  speed: number
  status: TransferStatus
  error?: string
}

/** Above this size downloads are handed to the browser, which streams to disk. */
export const IN_PAGE_DOWNLOAD_LIMIT = 64 * 1024 * 1024
const MAX_PARALLEL = 2

let transfers: Transfer[] = []
let counter = 0
const listeners = new Set<() => void>()
const jobs = new Map<string, { file?: File; abort?: () => void }>()
let completion: ((t: Transfer) => void) | null = null

const emit = () => listeners.forEach((l) => l())
function patch(id: string, p: Partial<Transfer>) {
  transfers = transfers.map((t) => (t.id === id ? { ...t, ...p } : t))
  emit()
}
const find = (id: string) => transfers.find((t) => t.id === id)

export function useTransfers(): Transfer[] {
  return useSyncExternalStore(
    (l) => { listeners.add(l); return () => { listeners.delete(l) } },
    () => transfers,
  )
}
export function onTransferDone(fn: ((t: Transfer) => void) | null) { completion = fn }

function pump() {
  let running = transfers.filter((t) => t.status === 'active' || t.status === 'finalizing').length
  for (const t of transfers) {
    if (running >= MAX_PARALLEL) break
    if (t.status !== 'queued') continue
    running++
    patch(t.id, { status: 'active', loaded: 0, speed: 0, error: undefined })
    void (t.kind === 'upload' ? runUpload(t.id) : runDownload(t.id))
  }
}

function finish(id: string, status: TransferStatus, error?: string) {
  const job = jobs.get(id)
  if (job) job.abort = undefined
  patch(id, { status, error, speed: 0 })
  const t = find(id)
  if (t && status === 'done' && completion) completion(t)
  pump()
}

function speedTracker() {
  let lastT = performance.now(), lastB = 0, speed = 0, lastEmit = 0
  return (loaded: number, emitFn: (loaded: number, speed: number) => void) => {
    const now = performance.now()
    const dt = now - lastT
    if (dt >= 500) {
      const inst = (loaded - lastB) / (dt / 1000)
      speed = speed ? speed * 0.6 + inst * 0.4 : inst
      lastT = now; lastB = loaded
    }
    if (now - lastEmit > 150) { lastEmit = now; emitFn(loaded, speed) }
  }
}

function runUpload(id: string) {
  const t = find(id), job = jobs.get(id)
  if (!t || !job?.file) return finish(id, 'failed', 'The file is no longer available. Select it again.')
  const file = job.file
  if (file.size === 0) return finish(id, 'failed', "This server can't store empty (0 byte) files.")

  const xhr = new XMLHttpRequest()
  xhr.open('PUT', `${getSharePath()}/${encodePath(t.path)}`)
  job.abort = () => xhr.abort()
  const track = speedTracker()
  xhr.upload.onprogress = (e) => track(e.loaded, (loaded, speed) => patch(id, { loaded: Math.min(loaded, file.size), speed }))
  // All bytes have left this device; the server may still be writing them to storage.
  xhr.upload.onload = () => patch(id, { loaded: file.size, status: 'finalizing', speed: 0 })
  xhr.onload = () => {
    if (xhr.status >= 200 && xhr.status < 300) finish(id, 'done')
    else finish(id, 'failed', (xhr.responseText || '').slice(0, 160) || `The server answered ${xhr.status}.`)
  }
  xhr.onerror = () => finish(id, 'failed', NETWORK_MESSAGE)
  xhr.onabort = () => finish(id, 'canceled')
  xhr.send(file)
}

async function runDownload(id: string) {
  const t = find(id), job = jobs.get(id)
  if (!t || !job) return
  const ctrl = new AbortController()
  job.abort = () => ctrl.abort()
  try {
    const res = await fetch(`${getSharePath()}/${encodePath(t.path)}`, { signal: ctrl.signal })
    if (!res.ok) throw new ApiError('http', `The server answered ${res.status}.`, res.status)
    const type = res.headers.get('content-type') || ''
    let blob: Blob
    if (res.body) {
      const reader = res.body.getReader()
      const chunks: Uint8Array[] = []
      const track = speedTracker()
      let loaded = 0
      for (;;) {
        const { done, value } = await reader.read()
        if (done) break
        if (value) {
          chunks.push(value); loaded += value.length
          track(loaded, (l, speed) => patch(id, { loaded: l, speed }))
        }
      }
      blob = new Blob(chunks as BlobPart[], { type })
    } else {
      blob = await res.blob()
    }
    patch(id, { loaded: blob.size, total: blob.size })
    saveBlob(blob, t.name)
    finish(id, 'done')
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') finish(id, 'canceled')
    else if (e instanceof ApiError) finish(id, 'failed', e.message)
    else if (e instanceof TypeError) finish(id, 'failed', NETWORK_MESSAGE)
    else finish(id, 'failed', describeError(e))
  }
}

function clickDownload(href: string, name: string) {
  const a = document.createElement('a')
  a.href = href
  a.download = name
  a.rel = 'noopener'
  document.body.appendChild(a)
  a.click()
  a.remove()
}
function saveBlob(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob)
  clickDownload(url, name)
  setTimeout(() => URL.revokeObjectURL(url), 60_000)
}

export function enqueueUploads(files: File[], dir: string) {
  const added: Transfer[] = files.map((file) => {
    const id = `t${++counter}`
    jobs.set(id, { file })
    return { id, kind: 'upload', name: file.name, path: joinPath(dir, file.name), dir, total: file.size, loaded: 0, speed: 0, status: 'queued' }
  })
  transfers = [...added, ...transfers]
  emit(); pump()
}

/** Returns how many files were handed to the browser instead of tracked in-page. */
export function enqueueDownloads(entries: Entry[]): number {
  let handedOff = 0
  const added: Transfer[] = []
  for (const e of entries) {
    if (e.directory) continue
    if (e.size > IN_PAGE_DOWNLOAD_LIMIT) {
      clickDownload(fileUrl(e.path), e.name)
      handedOff++
      continue
    }
    const id = `t${++counter}`
    jobs.set(id, {})
    added.push({ id, kind: 'download', name: e.name, path: e.path, dir: e.path.split('/').slice(0, -1).join('/'), total: e.size, loaded: 0, speed: 0, status: 'queued' })
  }
  if (added.length) { transfers = [...added, ...transfers]; emit(); pump() }
  return handedOff
}

export function cancelTransfer(id: string) {
  const t = find(id)
  if (!t) return
  if (t.status === 'queued') return finish(id, 'canceled')
  jobs.get(id)?.abort?.()
}
export function retryTransfer(id: string) {
  patch(id, { status: 'queued', loaded: 0, speed: 0, error: undefined })
  pump()
}
export function dismissTransfer(id: string) {
  jobs.delete(id)
  transfers = transfers.filter((t) => t.id !== id)
  emit()
}
export function clearFinished() {
  const keep = (t: Transfer) => t.status === 'queued' || t.status === 'active' || t.status === 'finalizing'
  transfers.filter((t) => !keep(t)).forEach((t) => jobs.delete(t.id))
  transfers = transfers.filter(keep)
  emit()
}
