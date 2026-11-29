import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { CheckSquare, CircleAlert, Download, Eye, FolderOpen, Trash2, Upload, WifiOff } from 'lucide-react'
import { ApiError, describeError, setSharePath } from '../../api/client'
import { checkSharePath, deleteEntry, listDirectory, parentPath, type Entry } from '../../api/files'
import { enqueueDownloads, enqueueUploads, onTransferDone, useTransfers } from '../../api/transfers'
import { FileCollection, type ItemHandlers } from '../../components/FileView'
import { Breadcrumbs, FilterChips, Header, SelectionBar, type FilterId } from '../../components/Header'
import { ActionMenu, ConfirmDelete, ReplaceDialog, SettingsDialog, type MenuAction } from '../../components/Menus'
import { Preview } from '../../components/Preview'
import { TransferPanel, TransferPill } from '../../components/Transfers'
import { Button, IconButton, Toast } from '../../components/ui'
import { categoryOf, isPreviewable } from '../../lib/fileTypes'
import { applyTheme, getThemePref, isDark, type ThemePref } from '../../lib/theme'
import { useHashPath } from '../../lib/useHashPath'

type Load = { status: 'loading' | 'ready' | 'error'; entries: Entry[]; error?: string; code?: number }
type EntryWithHandle = DataTransferItem & { webkitGetAsEntry?: () => { isDirectory: boolean } | null }

export default function App() {
  const [path, go] = useHashPath()
  const [load, setLoad] = useState<Load>({ status: 'loading', entries: [] })
  const [view, setView] = useState<'grid' | 'list'>(() => {
    try { return localStorage.getItem('localbridge.view') === 'list' ? 'list' : 'grid' } catch { return 'grid' }
  })
  const [query, setQuery] = useState('')
  const [filter, setFilter] = useState<FilterId>('all')
  const [selected, setSelected] = useState<Set<string>>(new Set())
  const [selectMode, setSelectMode] = useState(false)
  const [menu, setMenu] = useState<{ entry: Entry; x: number; y: number } | null>(null)
  const [previewName, setPreviewName] = useState<string | null>(null)
  const [deleting, setDeleting] = useState<Entry[] | null>(null)
  const [replace, setReplace] = useState<{ files: File[]; names: string[] } | null>(null)
  const [panel, setPanel] = useState<'transfers' | 'settings' | null>(null)
  const [toast, setToast] = useState<string | null>(null)
  const [themePref, setThemePref] = useState<ThemePref>(getThemePref)
  const [dark, setDark] = useState(isDark)
  const [shareOk, setShareOk] = useState(true)
  const [shareKey, setShareKey] = useState(0)
  const [dragging, setDragging] = useState(false)
  const transfers = useTransfers()

  const fileInput = useRef<HTMLInputElement>(null)
  const toastTimer = useRef<number>()
  const reqId = useRef(0)
  const ctrl = useRef<AbortController>()
  const pathRef = useRef(path)
  pathRef.current = path

  const say = useCallback((m: string) => {
    setToast(m)
    window.clearTimeout(toastTimer.current)
    toastTimer.current = window.setTimeout(() => setToast(null), 3800)
  }, [])

  // ---- listing -------------------------------------------------------------
  const reload = useCallback(async (p: string, silent = false) => {
    ctrl.current?.abort()
    const c = new AbortController()
    ctrl.current = c
    const id = ++reqId.current
    if (!silent) setLoad({ status: 'loading', entries: [] })
    try {
      const entries = await listDirectory(p, c.signal)
      if (id === reqId.current) setLoad({ status: 'ready', entries })
    } catch (e) {
      if (id !== reqId.current || (e instanceof ApiError && e.kind === 'aborted')) return
      if (silent) say(describeError(e))
      else setLoad({ status: 'error', entries: [], error: describeError(e), code: e instanceof ApiError ? e.status : 0 })
    }
  }, [say])

  useEffect(() => {
    setSelected(new Set()); setSelectMode(false); setQuery(''); setFilter('all'); setPreviewName(null)
    void reload(path)
  }, [path, reload])

  useEffect(() => {
    let t: number | undefined
    onTransferDone((tr) => {
      if (tr.kind !== 'upload' || tr.dir !== pathRef.current) return
      window.clearTimeout(t)
      t = window.setTimeout(() => void reload(pathRef.current, true), 400)
    })
    return () => onTransferDone(null)
  }, [reload])

  // The share path can't be read from the server, so verify it once listing works.
  useEffect(() => {
    if (load.status === 'ready') void checkSharePath(localStorage.getItem('localbridge.sharePath') ?? '/files').then(setShareOk)
  }, [load.status === 'ready', shareKey]) // eslint-disable-line react-hooks/exhaustive-deps

  // ---- theme ---------------------------------------------------------------
  useEffect(() => {
    applyTheme(themePref)
    setDark(isDark())
    if (themePref !== 'system') return
    const mq = matchMedia('(prefers-color-scheme: dark)')
    const f = () => { applyTheme('system'); setDark(isDark()) }
    mq.addEventListener('change', f)
    return () => mq.removeEventListener('change', f)
  }, [themePref])

  // ---- derived -------------------------------------------------------------
  const visible = useMemo(() => {
    const q = query.trim().toLowerCase()
    return load.entries.filter((e) => {
      if (q && !e.name.toLowerCase().includes(q)) return false
      if (filter === 'all') return true
      const c = categoryOf(e)
      if (filter === 'other') return c !== 'folder' && c !== 'image' && c !== 'video' && c !== 'audio'
      return c === filter
    })
  }, [load.entries, query, filter])
  const previewList = useMemo(() => visible.filter((e) => isPreviewable(categoryOf(e))), [visible])
  const previewIndex = previewName ? previewList.findIndex((e) => e.name === previewName) : -1
  const selectedEntries = load.entries.filter((e) => selected.has(e.name))
  const activeCount = transfers.filter((t) => t.status === 'queued' || t.status === 'active' || t.status === 'finalizing').length

  // ---- actions -------------------------------------------------------------
  const download = (list: Entry[]) => {
    const files = list.filter((e) => !e.directory)
    if (!files.length) return say('Folders can’t be downloaded. Open one and pick its files.')
    const handed = enqueueDownloads(files)
    if (handed) say(`${handed} large ${handed === 1 ? 'file is' : 'files are'} downloading in your browser.`)
    else if (files.length < list.length) say('Folders were skipped. Only files can be downloaded.')
  }

  const runDelete = async () => {
    const list = deleting ?? []
    setDeleting(null)
    let failed = 0
    for (const e of list) {
      try { await deleteEntry(e.path) } catch { failed++ }
    }
    setSelected(new Set()); setSelectMode(false)
    say(failed ? `${failed} ${failed === 1 ? 'item' : 'items'} couldn’t be deleted.` : list.length === 1 ? `Deleted ${list[0].name}` : `Deleted ${list.length} items`)
    void reload(path, true)
  }

  const beginUpload = (files: File[]) => {
    if (!files.length) return
    const existing = new Set(load.entries.map((e) => e.name))
    const clash = files.filter((f) => existing.has(f.name))
    if (clash.length) setReplace({ files, names: clash.map((f) => f.name) })
    else enqueueUploads(files, path)
  }
  const beginUploadRef = useRef(beginUpload)
  beginUploadRef.current = beginUpload

  useEffect(() => {
    let depth = 0
    const hasFiles = (e: DragEvent) => !!e.dataTransfer && Array.from(e.dataTransfer.types).includes('Files')
    const enter = (e: DragEvent) => { if (hasFiles(e)) { e.preventDefault(); depth++; setDragging(true) } }
    const over = (e: DragEvent) => { if (hasFiles(e)) e.preventDefault() }
    const leave = (e: DragEvent) => { if (hasFiles(e)) { depth = Math.max(0, depth - 1); if (!depth) setDragging(false) } }
    const drop = (e: DragEvent) => {
      if (!hasFiles(e)) return
      e.preventDefault(); depth = 0; setDragging(false)
      const files: File[] = []
      let dirs = 0
      const items = e.dataTransfer!.items
      if (items && items.length) {
        for (const it of Array.from(items)) {
          if (it.kind !== 'file') continue
          if ((it as EntryWithHandle).webkitGetAsEntry?.()?.isDirectory) { dirs++; continue }
          const f = it.getAsFile()
          if (f) files.push(f)
        }
      } else files.push(...Array.from(e.dataTransfer!.files))
      if (dirs) say('Folders can’t be uploaded. Drop files instead.')
      beginUploadRef.current(files)
    }
    addEventListener('dragenter', enter); addEventListener('dragover', over)
    addEventListener('dragleave', leave); addEventListener('drop', drop)
    return () => {
      removeEventListener('dragenter', enter); removeEventListener('dragover', over)
      removeEventListener('dragleave', leave); removeEventListener('drop', drop)
    }
  }, [say])

  useEffect(() => {
    const k = (e: KeyboardEvent) => { if (e.key === 'Escape' && selectMode && !menu && !deleting && !panel) { setSelectMode(false); setSelected(new Set()) } }
    addEventListener('keydown', k)
    return () => removeEventListener('keydown', k)
  }, [selectMode, menu, deleting, panel])

  const toggle = (e: Entry) => {
    const n = new Set(selected)
    if (n.has(e.name)) n.delete(e.name); else n.add(e.name)
    setSelected(n)
  }
  const startSelect = (e?: Entry) => { setSelectMode(true); setSelected(new Set(e ? [e.name] : [])) }

  const handlers: ItemHandlers = {
    selected, selectMode,
    onToggle: toggle,
    onLongPress: (e) => (selectMode ? toggle(e) : startSelect(e)),
    onMenu: (entry, x, y) => setMenu({ entry, x, y }),
    onOpen: (e, x, y) => {
      if (e.directory) return go(e.path)
      if (isPreviewable(categoryOf(e))) return setPreviewName(e.name)
      setMenu({ entry: e, x, y })
    },
  }

  const actionsFor = (e: Entry): MenuAction[] => {
    const a: MenuAction[] = []
    if (e.directory) a.push({ label: 'Open', icon: FolderOpen, run: () => go(e.path) })
    else {
      if (isPreviewable(categoryOf(e))) a.push({ label: 'Preview', icon: Eye, run: () => setPreviewName(e.name) })
      a.push({ label: 'Download', icon: Download, run: () => download([e]) })
    }
    a.push({ label: 'Select', icon: CheckSquare, run: () => startSelect(e) })
    a.push({ label: 'Delete', icon: Trash2, danger: true, run: () => setDeleting([e]) })
    return a
  }

  // ---- render --------------------------------------------------------------
  const here = path ? path.split('/').pop()! : 'Shared'
  return (
    <div className="flex min-h-full flex-col">
      <Header
        query={query} onQuery={setQuery}
        view={view} onView={(v) => { setView(v); try { localStorage.setItem('localbridge.view', v) } catch { /* ignore */ } }}
        dark={dark} onToggleTheme={() => setThemePref(dark ? 'light' : 'dark')}
        activeTransfers={activeCount} onTransfers={() => setPanel('transfers')} onSettings={() => setPanel('settings')}
      />

      <main className="px-safe mx-auto w-full max-w-7xl flex-1 pb-44 pt-2">
        {!shareOk && (
          <div className="mb-3 flex items-start gap-3 rounded-2xl border border-line bg-panel p-3 text-sm">
            <CircleAlert size={20} className="mt-0.5 shrink-0 text-danger" />
            <p className="flex-1">Downloads and uploads can’t find the file path. Set it to match the LocalBridge app.</p>
            <Button onClick={() => setPanel('settings')}>Open settings</Button>
          </div>
        )}

        <div className="flex items-center gap-1">
          <div className="min-w-0 flex-1"><Breadcrumbs path={path} onGo={go} onUp={() => go(parentPath(path))} /></div>
          <IconButton label={selectMode ? 'Exit selection' : 'Select items'} active={selectMode} onClick={() => (selectMode ? (setSelectMode(false), setSelected(new Set())) : startSelect())}>
            <CheckSquare size={20} />
          </IconButton>
          <Button kind="primary" className="ml-1 hidden sm:inline-flex" onClick={() => fileInput.current?.click()}><Upload size={18} /> Upload</Button>
        </div>

        <FilterChips value={filter} onChange={setFilter} />

        <div className="mt-3">
          {load.status === 'loading' && (
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6" aria-busy="true" aria-label="Loading files">
              {Array.from({ length: 8 }, (_, i) => <div key={i} className="aspect-[4/5] animate-pulse rounded-2xl bg-sunken" />)}
            </div>
          )}
          {load.status === 'error' && (
            <Notice
              icon={<WifiOff size={30} />}
              title={load.code === 404 ? 'This folder isn’t there anymore' : 'Couldn’t load this folder'}
              text={load.error ?? ''}
              action={load.code === 404 ? <Button kind="primary" onClick={() => go('')}>Go to Shared</Button> : <Button kind="primary" onClick={() => void reload(path)}>Try again</Button>}
            />
          )}
          {load.status === 'ready' && load.entries.length === 0 && (
            <Notice
              icon={<FolderOpen size={30} />} title={`${here} is empty`}
              text="Upload files from this device, or add them on the phone. They appear here."
              action={<Button kind="primary" onClick={() => fileInput.current?.click()}><Upload size={18} /> Upload files</Button>}
            />
          )}
          {load.status === 'ready' && load.entries.length > 0 && visible.length === 0 && (
            <Notice icon={<FolderOpen size={30} />} title="Nothing matches" text="Try a different name or choose All." action={<Button onClick={() => { setQuery(''); setFilter('all') }}>Clear filter</Button>} />
          )}
          {load.status === 'ready' && visible.length > 0 && <FileCollection entries={visible} view={view} handlers={handlers} />}
        </div>
      </main>

      <input ref={fileInput} type="file" multiple hidden onChange={(e) => { const f = Array.from(e.target.files ?? []); e.target.value = ''; beginUpload(f) }} />

      {selectMode ? (
        <SelectionBar
          count={selected.size} canDownload={selectedEntries.some((e) => !e.directory)}
          onDownload={() => download(selectedEntries)} onDelete={() => selectedEntries.length && setDeleting(selectedEntries)}
          onAll={() => setSelected(new Set(visible.map((e) => e.name)))}
          onClose={() => { setSelectMode(false); setSelected(new Set()) }}
        />
      ) : (
        <button
          type="button" aria-label="Upload files" onClick={() => fileInput.current?.click()}
          className="bottom-safe fixed right-4 z-30 flex h-14 w-14 items-center justify-center rounded-full bg-accent text-onaccent shadow-pop active:scale-95 sm:hidden"
        >
          <Upload size={24} />
        </button>
      )}

      {!selectMode && panel !== 'transfers' && <TransferPill transfers={transfers} onOpen={() => setPanel('transfers')} />}

      {menu && <ActionMenu entry={menu.entry} x={menu.x} y={menu.y} actions={actionsFor(menu.entry)} onClose={() => setMenu(null)} />}
      {deleting && <ConfirmDelete entries={deleting} onConfirm={() => void runDelete()} onClose={() => setDeleting(null)} />}
      {replace && (
        <ReplaceDialog
          names={replace.names}
          onClose={() => setReplace(null)}
          onReplace={() => { enqueueUploads(replace.files, path); setReplace(null) }}
          onSkip={() => { const rest = replace.files.filter((f) => !replace.names.includes(f.name)); if (rest.length) enqueueUploads(rest, path); setReplace(null) }}
        />
      )}
      {panel === 'transfers' && <TransferPanel transfers={transfers} onClose={() => setPanel(null)} />}
      {panel === 'settings' && (
        <SettingsDialog
          theme={themePref} onTheme={setThemePref} onClose={() => setPanel(null)}
          onSharePath={(s) => { setSharePath(s); setShareKey((k) => k + 1); say('Saved') }}
        />
      )}
      {previewIndex >= 0 && (
        <Preview entries={previewList} index={previewIndex} onIndex={(i) => setPreviewName(previewList[i].name)} onClose={() => setPreviewName(null)} onDownload={(e) => download([e])} />
      )}

      {dragging && (
        <div className="pointer-events-none fixed inset-3 z-[55] flex animate-fade items-center justify-center rounded-3xl border-2 border-dashed border-accent bg-canvas/85 backdrop-blur-sm">
          <p className="text-lg font-semibold">Drop files to upload to {here}</p>
        </div>
      )}
      <Toast message={toast} />
    </div>
  )
}

function Notice(p: { icon: ReactNode; title: string; text: string; action?: ReactNode }) {
  return (
    <div className="mx-auto flex max-w-sm flex-col items-center px-4 py-16 text-center">
      <span className="mb-4 flex h-16 w-16 items-center justify-center rounded-full bg-sunken text-muted">{p.icon}</span>
      <h2 className="text-lg font-semibold">{p.title}</h2>
      <p className="mb-5 mt-1 text-sm text-muted">{p.text}</p>
      {p.action}
    </div>
  )
}
