import { useCallback, useEffect, useState } from 'react'

// Hash routing (#/Photos/Trip) so refreshing never needs server support.
function parse(): string {
  return location.hash.replace(/^#\/?/, '').split('/').filter(Boolean)
    .map((s) => { try { return decodeURIComponent(s) } catch { return s } }).join('/')
}
export function useHashPath() {
  const [path, setPath] = useState(parse)
  useEffect(() => {
    const f = () => setPath(parse())
    addEventListener('hashchange', f)
    return () => removeEventListener('hashchange', f)
  }, [])
  const go = useCallback((p: string) => {
    const enc = p.split('/').filter(Boolean).map(encodeURIComponent).join('/')
    location.hash = '/' + enc
  }, [])
  return [path, go] as const
}
