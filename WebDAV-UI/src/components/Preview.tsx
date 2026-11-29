import { useEffect, useState } from 'react'
import { ChevronLeft, ChevronRight, Download, X } from 'lucide-react'
import { fileUrl, type Entry } from '../api/files'
import { categoryOf } from '../lib/fileTypes'
import { formatBytes } from '../lib/format'
import { Button, IconButton } from './ui'

export function Preview(p: { entries: Entry[]; index: number; onIndex: (i: number) => void; onClose: () => void; onDownload: (e: Entry) => void }) {
  const entry = p.entries[p.index]
  const [failed, setFailed] = useState(false)
  const { index, entries, onIndex, onClose } = p
  useEffect(() => setFailed(false), [entry?.name])
  useEffect(() => {
    const k = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
      if (e.key === 'ArrowRight' && index < entries.length - 1) onIndex(index + 1)
      if (e.key === 'ArrowLeft' && index > 0) onIndex(index - 1)
    }
    addEventListener('keydown', k)
    const prev = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    return () => { removeEventListener('keydown', k); document.body.style.overflow = prev }
  }, [index, entries.length, onIndex, onClose])
  if (!entry) return null
  const cat = categoryOf(entry)
  const src = fileUrl(entry.path)
  return (
    <div role="dialog" aria-modal="true" aria-label={`Preview ${entry.name}`} className="fixed inset-0 z-50 flex animate-fade flex-col bg-black text-white">
      <div className="pt-safe px-safe flex items-center gap-2 py-2">
        <IconButton label="Close preview" onClick={p.onClose} className="text-white"><X size={22} /></IconButton>
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-semibold">{entry.name}</p>
          <p className="text-xs tabular-nums text-white/60">{formatBytes(entry.size)} · {p.index + 1} of {p.entries.length}</p>
        </div>
        <IconButton label="Download" onClick={() => p.onDownload(entry)} className="text-white"><Download size={20} /></IconButton>
      </div>
      <div className="relative flex min-h-0 flex-1 items-center justify-center px-2">
        {failed ? (
          <div className="max-w-xs text-center">
            <p className="mb-4 text-sm text-white/80">This browser can’t show this file here. You can still download it.</p>
            <Button kind="primary" onClick={() => p.onDownload(entry)}><Download size={18} /> Download</Button>
          </div>
        ) : cat === 'image' ? (
          <img key={entry.name} src={src} alt={entry.name} onError={() => setFailed(true)} className="max-h-full max-w-full object-contain" />
        ) : cat === 'video' ? (
          <video key={entry.name} src={src} controls playsInline preload="metadata" onError={() => setFailed(true)} className="max-h-full max-w-full" />
        ) : (
          <audio key={entry.name} src={src} controls preload="metadata" onError={() => setFailed(true)} className="w-full max-w-md" />
        )}
        {p.index > 0 && (
          <button type="button" aria-label="Previous" onClick={() => p.onIndex(p.index - 1)} className="absolute left-2 top-1/2 hidden h-12 w-12 -translate-y-1/2 items-center justify-center rounded-full bg-white/10 sm:flex"><ChevronLeft size={24} /></button>
        )}
        {p.index < p.entries.length - 1 && (
          <button type="button" aria-label="Next" onClick={() => p.onIndex(p.index + 1)} className="absolute right-2 top-1/2 hidden h-12 w-12 -translate-y-1/2 items-center justify-center rounded-full bg-white/10 sm:flex"><ChevronRight size={24} /></button>
        )}
      </div>
      <div className="pb-safe flex items-center justify-center gap-3 py-3 sm:hidden">
        <Button disabled={p.index === 0} onClick={() => p.onIndex(p.index - 1)}><ChevronLeft size={18} /> Previous</Button>
        <Button disabled={p.index >= p.entries.length - 1} onClick={() => p.onIndex(p.index + 1)}>Next <ChevronRight size={18} /></Button>
      </div>
    </div>
  )
}
