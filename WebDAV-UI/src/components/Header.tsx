import { useEffect, useRef } from 'react'
import { ArrowLeft, ChevronRight, Download, LayoutGrid, List, Moon, Search, Settings, Sun, Trash2, X, ArrowDownUp } from 'lucide-react'
import { IconButton, cx } from './ui'

export function BrandMark({ size = 30 }: { size?: number }) {
  return (
    <svg viewBox="0 0 32 32" width={size} height={size} aria-hidden="true">
      <rect width="32" height="32" rx="9" fill="rgb(var(--accent))" />
      <path d="M6 21c3-9 17-9 20 0M5 22h22" fill="none" stroke="rgb(var(--on-accent))" strokeWidth="2.4" strokeLinecap="round" />
    </svg>
  )
}

export function Header(p: {
  query: string; onQuery: (v: string) => void
  view: 'grid' | 'list'; onView: (v: 'grid' | 'list') => void
  dark: boolean; onToggleTheme: () => void
  activeTransfers: number; onTransfers: () => void; onSettings: () => void
}) {
  return (
    <header className="sticky top-0 z-30 border-b border-line bg-canvas/90 backdrop-blur pt-safe">
      <div className="px-safe flex items-center gap-2 py-2">
        <div className="flex items-center gap-2.5 pr-1">
          <BrandMark />
          <span className="hidden text-[17px] font-semibold tracking-tight sm:block">LocalBridge</span>
        </div>
        <label className="relative mx-1 flex h-11 min-w-0 flex-1 items-center sm:max-w-md">
          <Search size={18} className="pointer-events-none absolute left-3.5 text-muted" />
          <input
            type="search" value={p.query} onChange={(e) => p.onQuery(e.target.value)}
            placeholder="Filter this folder" aria-label="Filter this folder" enterKeyHint="search"
            className="h-full w-full rounded-full border border-line bg-panel pl-10 pr-4 text-[15px] outline-none placeholder:text-muted focus:border-accent"
          />
        </label>
        <div className="ml-auto flex items-center">
          <IconButton label={p.view === 'grid' ? 'Switch to list' : 'Switch to grid'} onClick={() => p.onView(p.view === 'grid' ? 'list' : 'grid')}>
            {p.view === 'grid' ? <List size={20} /> : <LayoutGrid size={20} />}
          </IconButton>
          <IconButton label="Transfers" onClick={p.onTransfers} badge={p.activeTransfers}><ArrowDownUp size={20} /></IconButton>
          <IconButton label={p.dark ? 'Use light theme' : 'Use dark theme'} onClick={p.onToggleTheme} className="hidden sm:inline-flex">
            {p.dark ? <Sun size={20} /> : <Moon size={20} />}
          </IconButton>
          <IconButton label="Settings" onClick={p.onSettings}><Settings size={20} /></IconButton>
        </div>
      </div>
    </header>
  )
}

export function Breadcrumbs({ path, onGo, onUp }: { path: string; onGo: (p: string) => void; onUp: () => void }) {
  const ref = useRef<HTMLDivElement>(null)
  const parts = path.split('/').filter(Boolean)
  useEffect(() => { ref.current?.scrollTo({ left: 99999 }) }, [path])
  return (
    <nav aria-label="Folder path" className="flex min-w-0 items-center gap-1">
      <IconButton label="Up one folder" disabled={!path} onClick={onUp}><ArrowLeft size={20} /></IconButton>
      <div ref={ref} className="no-scrollbar flex min-w-0 flex-1 items-center overflow-x-auto whitespace-nowrap">
        <Crumb label="Shared" current={!parts.length} onClick={() => onGo('')} />
        {parts.map((name, i) => (
          <span key={i} className="flex items-center">
            <ChevronRight size={16} className="shrink-0 text-muted" />
            <Crumb label={name} current={i === parts.length - 1} onClick={() => onGo(parts.slice(0, i + 1).join('/'))} />
          </span>
        ))}
      </div>
    </nav>
  )
}
function Crumb({ label, current, onClick }: { label: string; current: boolean; onClick: () => void }) {
  return (
    <button
      type="button" onClick={onClick} aria-current={current ? 'page' : undefined}
      className={cx('h-10 rounded-full px-3 text-[15px]', current ? 'font-semibold' : 'text-muted active:bg-sunken')}
    >
      {label}
    </button>
  )
}

export const FILTERS = [
  { id: 'all', label: 'All' }, { id: 'folder', label: 'Folders' }, { id: 'image', label: 'Images' },
  { id: 'video', label: 'Video' }, { id: 'audio', label: 'Audio' }, { id: 'other', label: 'Other' },
] as const
export type FilterId = (typeof FILTERS)[number]['id']

export function FilterChips({ value, onChange }: { value: FilterId; onChange: (v: FilterId) => void }) {
  return (
    <div className="no-scrollbar -mx-1 flex gap-2 overflow-x-auto px-1 py-1" role="tablist" aria-label="Filter by type">
      {FILTERS.map((f) => (
        <button
          key={f.id} type="button" role="tab" aria-selected={value === f.id} onClick={() => onChange(f.id)}
          className={cx('h-9 shrink-0 rounded-full border px-4 text-sm font-medium', value === f.id ? 'border-accent bg-accent text-onaccent' : 'border-line bg-panel text-muted')}
        >
          {f.label}
        </button>
      ))}
    </div>
  )
}

export function SelectionBar(p: {
  count: number; canDownload: boolean
  onDownload: () => void; onDelete: () => void; onAll: () => void; onClose: () => void
}) {
  return (
    <div className="bottom-safe fixed inset-x-0 z-40 flex justify-center px-3">
      <div className="flex w-full max-w-xl animate-rise items-center gap-1 rounded-full border border-line bg-panel p-1.5 shadow-pop">
        <IconButton label="Exit selection" onClick={p.onClose}><X size={20} /></IconButton>
        <button type="button" onClick={p.onAll} className="mr-auto h-11 rounded-full px-2 text-left text-sm font-semibold">
          {p.count} selected
          <span className="block text-xs font-normal text-muted">Tap to select all</span>
        </button>
        <IconButton label="Download selected" disabled={!p.canDownload} onClick={p.onDownload}><Download size={20} /></IconButton>
        <IconButton label="Delete selected" onClick={p.onDelete} className="text-danger"><Trash2 size={20} /></IconButton>
      </div>
    </div>
  )
}

