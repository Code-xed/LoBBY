import { useEffect, type ReactNode } from 'react'
import { X } from 'lucide-react'

export const cx = (...a: (string | false | null | undefined)[]) => a.filter(Boolean).join(' ')

export function IconButton(p: {
  label: string; onClick?: () => void; children: ReactNode
  active?: boolean; disabled?: boolean; badge?: number; className?: string
}) {
  return (
    <button
      type="button" aria-label={p.label} title={p.label} disabled={p.disabled} onClick={p.onClick}
      className={cx(
        'relative inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-full transition-colors',
        'active:bg-sunken disabled:opacity-40 [@media(hover:hover)]:hover:bg-sunken',
        p.active && 'bg-sunken', p.className,
      )}
    >
      {p.children}
      {p.badge ? (
        <span className="absolute right-0.5 top-0.5 min-w-[1.15rem] rounded-full bg-accent px-1 text-center text-[11px] font-semibold leading-[1.15rem] text-onaccent">
          {p.badge}
        </span>
      ) : null}
    </button>
  )
}

export function Button(p: {
  children: ReactNode; onClick?: () => void; kind?: 'primary' | 'quiet' | 'danger'
  disabled?: boolean; className?: string
}) {
  const kind = p.kind ?? 'quiet'
  return (
    <button
      type="button" onClick={p.onClick} disabled={p.disabled}
      className={cx(
        'inline-flex h-11 items-center justify-center gap-2 rounded-full px-5 text-sm font-semibold transition-opacity disabled:opacity-40',
        kind === 'primary' && 'bg-accent text-onaccent',
        kind === 'danger' && 'bg-danger text-white',
        kind === 'quiet' && 'bg-sunken text-ink',
        p.className,
      )}
    >
      {p.children}
    </button>
  )
}

/** Bottom sheet on phones; centered dialog or right drawer from the `sm` breakpoint up. */
export function Overlay(p: { title: string; onClose: () => void; variant?: 'dialog' | 'drawer'; children: ReactNode }) {
  const { onClose } = p
  useEffect(() => {
    const k = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose() }
    addEventListener('keydown', k)
    const prev = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    return () => { removeEventListener('keydown', k); document.body.style.overflow = prev }
  }, [onClose])
  const drawer = p.variant === 'drawer'
  return (
    <div
      role="dialog" aria-modal="true" aria-label={p.title}
      className={cx('fixed inset-0 z-50 flex', drawer ? 'items-end sm:items-stretch sm:justify-end' : 'items-end sm:items-center sm:justify-center')}
    >
      <div className="absolute inset-0 animate-fade bg-black/45" onClick={onClose} />
      <div
        className={cx(
          'pb-safe relative flex w-full animate-rise flex-col bg-panel shadow-sheet',
          drawer ? 'max-h-[88dvh] rounded-t-3xl sm:max-h-none sm:w-[26rem] sm:rounded-none sm:rounded-l-3xl'
                 : 'max-h-[88dvh] rounded-t-3xl sm:max-h-[80dvh] sm:w-[28rem] sm:rounded-3xl',
        )}
      >
        <div className="flex items-center justify-between gap-2 px-5 pb-1 pt-3">
          <h2 className="text-lg font-semibold">{p.title}</h2>
          <IconButton label="Close" onClick={onClose}><X size={20} /></IconButton>
        </div>
        <div className="min-h-0 flex-1 overflow-y-auto px-5 pb-5">{p.children}</div>
      </div>
    </div>
  )
}

export function Toast({ message }: { message: string | null }) {
  return (
    <div aria-live="polite" className="pointer-events-none fixed inset-x-0 top-0 z-[60] flex justify-center px-4 pt-safe">
      {message ? (
        <div className="mt-3 max-w-md animate-rise rounded-2xl bg-ink px-4 py-3 text-sm font-medium text-canvas shadow-pop">
          {message}
        </div>
      ) : null}
    </div>
  )
}
