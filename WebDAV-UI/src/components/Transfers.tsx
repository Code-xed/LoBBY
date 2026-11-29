import { ArrowDown, ArrowUp, Check, RotateCcw, X } from 'lucide-react'
import { cancelTransfer, clearFinished, dismissTransfer, retryTransfer, type Transfer } from '../api/transfers'
import { formatBytes, formatSpeed } from '../lib/format'
import { Button, Overlay, cx } from './ui'

const live = (t: Transfer) => t.status === 'queued' || t.status === 'active' || t.status === 'finalizing'
const fraction = (t: Transfer) => (t.total > 0 ? Math.min(1, t.loaded / t.total) : 0)

function Bar({ value, pulse }: { value: number; pulse?: boolean }) {
  return (
    <div className="h-1.5 overflow-hidden rounded-full bg-sunken">
      <div className={cx('h-full rounded-full bg-accent transition-[width] duration-200', pulse && 'animate-pulse')} style={{ width: `${Math.round(value * 100)}%` }} />
    </div>
  )
}

export function TransferPill({ transfers, onOpen }: { transfers: Transfer[]; onOpen: () => void }) {
  const active = transfers.filter(live)
  if (!active.length) return null
  const total = active.reduce((s, t) => s + t.total, 0)
  const loaded = active.reduce((s, t) => s + t.loaded, 0)
  const ups = active.filter((t) => t.kind === 'upload').length
  const verb = ups === active.length ? 'Uploading' : ups === 0 ? 'Downloading' : 'Transferring'
  const pct = total ? Math.round((loaded / total) * 100) : 0
  return (
    <button
      type="button" onClick={onOpen}
      className="bottom-safe fixed left-3 right-24 z-30 animate-rise rounded-2xl border border-line bg-panel p-3 text-left shadow-pop sm:left-6 sm:right-auto sm:w-80"
    >
      <span className="mb-2 flex justify-between text-sm font-semibold tabular-nums">
        <span>{verb} {active.length} {active.length === 1 ? 'file' : 'files'}</span><span>{pct}%</span>
      </span>
      <Bar value={total ? loaded / total : 0} />
    </button>
  )
}

function Row({ t }: { t: Transfer }) {
  const pct = Math.round(fraction(t) * 100)
  let line: string
  switch (t.status) {
    case 'queued': line = 'Waiting for a free slot'; break
    case 'active': line = `${formatBytes(t.loaded)} of ${formatBytes(t.total)} · ${pct}%${t.speed > 0 ? ` · ${formatSpeed(t.speed)}` : ''}`; break
    case 'finalizing': line = 'Saving to the shared folder…'; break
    case 'done': line = `${formatBytes(t.total)} · ${t.kind === 'upload' ? 'Uploaded' : 'Saved to this device'}`; break
    case 'canceled': line = 'Canceled'; break
    default: line = t.error || 'Failed'
  }
  const Icon = t.kind === 'upload' ? ArrowUp : ArrowDown
  return (
    <li className="rounded-2xl border border-line p-3">
      <div className="flex items-center gap-3">
        <span className={cx('flex h-9 w-9 shrink-0 items-center justify-center rounded-full', t.status === 'done' ? 'bg-accent text-onaccent' : 'bg-sunken')}>
          {t.status === 'done' ? <Check size={18} /> : <Icon size={18} />}
        </span>
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-medium">{t.name}</p>
          <p className={cx('text-xs tabular-nums', t.status === 'failed' ? 'text-danger' : 'text-muted')}>{line}</p>
        </div>
        {(t.status === 'queued' || t.status === 'active') && (
          <button type="button" aria-label={`Cancel ${t.name}`} onClick={() => cancelTransfer(t.id)} className="flex h-10 w-10 items-center justify-center rounded-full active:bg-sunken"><X size={18} /></button>
        )}
        {(t.status === 'failed' || t.status === 'canceled') && (
          <button type="button" aria-label={`Retry ${t.name}`} onClick={() => retryTransfer(t.id)} className="flex h-10 w-10 items-center justify-center rounded-full active:bg-sunken"><RotateCcw size={18} /></button>
        )}
        {!live(t) && (
          <button type="button" aria-label={`Remove ${t.name} from list`} onClick={() => dismissTransfer(t.id)} className="flex h-10 w-10 items-center justify-center rounded-full text-muted active:bg-sunken"><X size={18} /></button>
        )}
      </div>
      {(t.status === 'active' || t.status === 'finalizing') && <div className="mt-2.5"><Bar value={t.status === 'finalizing' ? 1 : fraction(t)} pulse={t.status === 'finalizing'} /></div>}
    </li>
  )
}

export function TransferPanel({ transfers, onClose }: { transfers: Transfer[]; onClose: () => void }) {
  const finished = transfers.some((t) => !live(t))
  return (
    <Overlay title="Transfers" variant="drawer" onClose={onClose}>
      {transfers.length === 0 ? (
        <p className="py-10 text-center text-sm text-muted">Uploads and downloads you start here will show their progress.</p>
      ) : (
        <>
          <ul className="flex flex-col gap-2">{transfers.map((t) => <Row key={t.id} t={t} />)}</ul>
          {finished && <div className="mt-4 flex justify-center"><Button onClick={clearFinished}>Clear finished</Button></div>}
        </>
      )}
      <p className="mt-4 text-center text-xs text-muted">Large downloads go straight to your browser’s own download list.</p>
    </Overlay>
  )
}
