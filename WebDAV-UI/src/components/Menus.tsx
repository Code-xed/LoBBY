import { useEffect, useState, type ReactNode } from 'react'
import { LoaderCircle, Monitor, Moon, Sun, Trash2, type LucideIcon } from 'lucide-react'
import { DEFAULT_SHARE_PATH, getSharePath, normalizeSharePath } from '../api/client'
import { checkSharePath, type Entry } from '../api/files'
import type { ThemePref } from '../lib/theme'
import { Button, Overlay, cx } from './ui'

export interface MenuAction { label: string; icon: LucideIcon; danger?: boolean; run: () => void }

/** Bottom sheet on phones, popover next to the pointer on larger screens. */
export function ActionMenu({ entry, x, y, actions, onClose }: { entry: Entry; x: number; y: number; actions: MenuAction[]; onClose: () => void }) {
  const wide = window.innerWidth >= 640
  const list = (
    <ul className="flex flex-col py-1">
      {actions.map((a) => (
        <li key={a.label}>
          <button
            type="button" onClick={() => { onClose(); a.run() }}
            className={cx('flex h-12 w-full items-center gap-3 rounded-xl px-3 text-[15px] font-medium active:bg-sunken', a.danger && 'text-danger')}
          >
            <a.icon size={20} /> {a.label}
          </button>
        </li>
      ))}
    </ul>
  )
  if (!wide) return <Overlay title={entry.name} onClose={onClose}>{list}</Overlay>
  return (
    <div className="fixed inset-0 z-50" onClick={onClose} onContextMenu={(e) => { e.preventDefault(); onClose() }}>
      <div
        role="menu" aria-label={entry.name}
        className="absolute w-56 animate-fade rounded-2xl border border-line bg-panel p-1 shadow-pop"
        style={{ left: Math.max(8, Math.min(x - 224, window.innerWidth - 232)), top: Math.max(8, Math.min(y, window.innerHeight - 56 * actions.length - 24)) }}
        onClick={(e) => e.stopPropagation()}
      >
        {list}
      </div>
    </div>
  )
}

export function ConfirmDelete({ entries, onConfirm, onClose }: { entries: Entry[]; onConfirm: () => void; onClose: () => void }) {
  const folders = entries.filter((e) => e.directory).length
  const title = entries.length === 1 ? `Delete “${entries[0].name}”?` : `Delete ${entries.length} items?`
  return (
    <Overlay title={title} onClose={onClose}>
      <p className="mb-5 text-sm text-muted">
        {folders ? 'Folders are removed with everything inside them. ' : ''}This deletes from the phone’s shared storage and can’t be undone.
      </p>
      <div className="flex justify-end gap-2">
        <Button onClick={onClose}>Keep</Button>
        <Button kind="danger" onClick={onConfirm}><Trash2 size={18} /> Delete</Button>
      </div>
    </Overlay>
  )
}

export function ReplaceDialog({ names, onReplace, onSkip, onClose }: { names: string[]; onReplace: () => void; onSkip: () => void; onClose: () => void }) {
  return (
    <Overlay title="Replace existing files?" onClose={onClose}>
      <p className="mb-2 text-sm text-muted">These names already exist in this folder. Uploading replaces them.</p>
      <ul className="mb-5 max-h-40 overflow-y-auto rounded-xl bg-sunken px-3 py-2 text-sm">
        {names.map((n) => <li key={n} className="truncate py-0.5">{n}</li>)}
      </ul>
      <div className="flex flex-wrap justify-end gap-2">
        <Button onClick={onClose}>Cancel</Button>
        <Button onClick={onSkip}>Skip these</Button>
        <Button kind="primary" onClick={onReplace}>Replace</Button>
      </div>
    </Overlay>
  )
}

function Seg<T extends string>({ value, options, onChange }: { value: T; options: { id: T; label: string; icon: ReactNode }[]; onChange: (v: T) => void }) {
  return (
    <div className="flex rounded-full bg-sunken p-1" role="radiogroup">
      {options.map((o) => (
        <button
          key={o.id} type="button" role="radio" aria-checked={value === o.id} onClick={() => onChange(o.id)}
          className={cx('flex h-10 flex-1 items-center justify-center gap-2 rounded-full text-sm font-medium', value === o.id && 'bg-panel shadow-sm')}
        >
          {o.icon}{o.label}
        </button>
      ))}
    </div>
  )
}

export function SettingsDialog(p: { theme: ThemePref; onTheme: (t: ThemePref) => void; onSharePath: (s: string) => void; onClose: () => void }) {
  const [path, setPath] = useState(getSharePath())
  const [state, setState] = useState<'idle' | 'testing' | 'ok' | 'bad'>('idle')
  useEffect(() => setState('idle'), [path])
  const test = async () => { setState('testing'); setState((await checkSharePath(path)) ? 'ok' : 'bad') }
  return (
    <Overlay title="Settings" onClose={p.onClose}>
      <h3 className="mb-2 text-sm font-semibold">Theme</h3>
      <Seg
        value={p.theme} onChange={p.onTheme}
        options={[
          { id: 'light', label: 'Light', icon: <Sun size={16} /> },
          { id: 'dark', label: 'Dark', icon: <Moon size={16} /> },
          { id: 'system', label: 'Auto', icon: <Monitor size={16} /> },
        ]}
      />
      <h3 className="mb-1 mt-6 text-sm font-semibold">File share path</h3>
      <p className="mb-2 text-xs text-muted">Must match “File share URL path” in the LocalBridge app. The default is {DEFAULT_SHARE_PATH}.</p>
      <input
        value={path} onChange={(e) => setPath(e.target.value)} autoCapitalize="none" autoCorrect="off" spellCheck={false}
        className="h-11 w-full rounded-xl border border-line bg-canvas px-3 outline-none focus:border-accent" aria-label="File share path"
      />
      <p className={cx('mt-2 min-h-[1.25rem] text-xs', state === 'bad' ? 'text-danger' : 'text-muted')} aria-live="polite">
        {state === 'testing' && 'Checking…'}
        {state === 'ok' && 'The server answered at this path.'}
        {state === 'bad' && `Nothing answered at ${normalizeSharePath(path)}/. Check the path in the LocalBridge app.`}
      </p>
      <div className="mt-3 flex justify-end gap-2">
        <Button onClick={test} disabled={state === 'testing'}>{state === 'testing' ? <LoaderCircle size={18} className="animate-spin" /> : null}Test</Button>
        <Button kind="primary" onClick={() => { p.onSharePath(path); p.onClose() }}>Save</Button>
      </div>
      <p className="mt-6 text-xs text-muted">Connected to {location.host}. Everything stays on your local network.</p>
    </Overlay>
  )
}

