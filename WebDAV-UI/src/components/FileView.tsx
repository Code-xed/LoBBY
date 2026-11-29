import { useRef, useState, type KeyboardEvent, type PointerEvent, type MouseEvent } from 'react'
import { Check, EllipsisVertical, File, FileArchive, FileAudio, FileCode, FileImage, FileText, FileVideo, Folder, type LucideIcon } from 'lucide-react'
import { fileUrl, type Entry } from '../api/files'
import { categoryOf, type Category } from '../lib/fileTypes'
import { formatBytes } from '../lib/format'
import { cx } from './ui'

const ICONS: Record<Category, LucideIcon> = {
  folder: Folder, image: FileImage, video: FileVideo, audio: FileAudio,
  document: FileText, archive: FileArchive, code: FileCode, other: File,
}
// The server has no thumbnail route, so small images are loaded as-is.
const THUMB_MAX = 6 * 1024 * 1024

export interface ItemHandlers {
  selected: Set<string>
  selectMode: boolean
  onOpen: (e: Entry, x: number, y: number) => void
  onToggle: (e: Entry) => void
  onMenu: (e: Entry, x: number, y: number) => void
  onLongPress: (e: Entry) => void
}

function useItem(entry: Entry, h: ItemHandlers) {
  const timer = useRef<number>()
  const fired = useRef(false)
  const ptype = useRef('mouse')
  const origin = useRef({ x: 0, y: 0 })
  const clear = () => { if (timer.current) { clearTimeout(timer.current); timer.current = undefined } }
  return {
    onPointerDown: (e: PointerEvent) => {
      fired.current = false
      ptype.current = e.pointerType
      if (e.pointerType !== 'touch') return
      origin.current = { x: e.clientX, y: e.clientY }
      timer.current = window.setTimeout(() => {
        fired.current = true
        navigator.vibrate?.(8)
        h.onLongPress(entry)
      }, 450)
    },
    onPointerMove: (e: PointerEvent) => {
      if (timer.current && Math.hypot(e.clientX - origin.current.x, e.clientY - origin.current.y) > 10) clear()
    },
    onPointerUp: clear, onPointerCancel: clear, onPointerLeave: clear,
    onClick: (e: MouseEvent) => {
      if (fired.current) { fired.current = false; return }
      if (h.selectMode || e.ctrlKey || e.metaKey) h.onToggle(entry)
      else h.onOpen(entry, e.clientX, e.clientY)
    },
    onKeyDown: (e: KeyboardEvent) => {
      if (e.key === 'Enter') h.onOpen(entry, window.innerWidth / 2, window.innerHeight / 3)
      if (e.key === ' ') { e.preventDefault(); h.onToggle(entry) }
    },
    onContextMenu: (e: MouseEvent) => {
      e.preventDefault()
      if (ptype.current !== 'touch') h.onMenu(entry, e.clientX, e.clientY)
    },
  }
}

function Thumb({ entry, cat, icon }: { entry: Entry; cat: Category; icon: number }) {
  const [failed, setFailed] = useState(false)
  const Icon = ICONS[cat]
  const img = cat === 'image' && !failed && entry.size <= THUMB_MAX
  return (
    <div className={cx('tone', `tone-${cat}`, 'flex h-full w-full items-center justify-center overflow-hidden rounded-xl')}>
      {img ? (
        <img src={fileUrl(entry.path)} alt="" loading="lazy" decoding="async" draggable={false}
             className="h-full w-full object-cover" onError={() => setFailed(true)} />
      ) : (
        <Icon size={icon} strokeWidth={1.75} />
      )}
    </div>
  )
}

function MenuButton({ entry, h, className }: { entry: Entry; h: ItemHandlers; className?: string }) {
  return (
    <button
      type="button" aria-label={`Actions for ${entry.name}`}
      onClick={(e) => { e.stopPropagation(); const r = e.currentTarget.getBoundingClientRect(); h.onMenu(entry, r.right - 8, r.bottom) }}
      onPointerDown={(e) => e.stopPropagation()}
      className={cx('flex h-10 w-10 items-center justify-center rounded-full', className)}
    >
      <EllipsisVertical size={18} />
    </button>
  )
}

function Tick({ on }: { on: boolean }) {
  return (
    <span className={cx('flex h-6 w-6 items-center justify-center rounded-full border-2', on ? 'border-accent bg-accent text-onaccent' : 'border-white/90 bg-black/25 text-transparent')}>
      <Check size={14} strokeWidth={3} />
    </span>
  )
}

function GridItem({ entry, h }: { entry: Entry; h: ItemHandlers }) {
  const cat = categoryOf(entry)
  const sel = h.selected.has(entry.name)
  return (
    <div
      {...useItem(entry, h)} role="button" tabIndex={0} aria-pressed={sel}
      className={cx('no-callout relative rounded-2xl border bg-panel p-2 transition-colors', sel ? 'border-accent ring-2 ring-accent/40' : 'border-line')}
    >
      <div className="relative aspect-square">
        <Thumb entry={entry} cat={cat} icon={40} />
        {(h.selectMode || sel) && <span className="absolute left-2 top-2"><Tick on={sel} /></span>}
        {!h.selectMode && <MenuButton entry={entry} h={h} className="absolute right-1 top-1 bg-panel/90 shadow-sm" />}
      </div>
      <p className="mt-2 line-clamp-2 break-words px-1 text-[13px] font-medium leading-snug">{entry.name}</p>
      <p className="mb-0.5 mt-0.5 px-1 text-xs tabular-nums text-muted">{entry.directory ? 'Folder' : formatBytes(entry.size)}</p>
    </div>
  )
}

function ListItem({ entry, h }: { entry: Entry; h: ItemHandlers }) {
  const cat = categoryOf(entry)
  const sel = h.selected.has(entry.name)
  return (
    <div
      {...useItem(entry, h)} role="button" tabIndex={0} aria-pressed={sel}
      className={cx('no-callout flex items-center gap-3 rounded-2xl border bg-panel py-2 pl-2 pr-1 transition-colors', sel ? 'border-accent ring-2 ring-accent/40' : 'border-line')}
    >
      <div className="relative h-12 w-12 shrink-0">
        <Thumb entry={entry} cat={cat} icon={22} />
        {(h.selectMode || sel) && <span className="absolute -left-1 -top-1"><Tick on={sel} /></span>}
      </div>
      <div className="min-w-0 flex-1">
        <p className="truncate text-[14px] font-medium">{entry.name}</p>
        <p className="text-xs tabular-nums text-muted">{entry.directory ? 'Folder' : formatBytes(entry.size)}</p>
      </div>
      {!h.selectMode && <MenuButton entry={entry} h={h} className="text-muted" />}
    </div>
  )
}

export function FileCollection({ entries, view, handlers }: { entries: Entry[]; view: 'grid' | 'list'; handlers: ItemHandlers }) {
  return view === 'grid' ? (
    <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6">
      {entries.map((e) => <GridItem key={e.name} entry={e} h={handlers} />)}
    </div>
  ) : (
    <div className="mx-auto flex max-w-3xl flex-col gap-2">
      {entries.map((e) => <ListItem key={e.name} entry={e} h={handlers} />)}
    </div>
  )
}
