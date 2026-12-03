import { useSyncExternalStore } from 'react';

function subscribe(onChange: () => void) {
  window.addEventListener('hashchange', onChange);
  return () => window.removeEventListener('hashchange', onChange);
}

/** Reads "#/view?name=value", which works inside any host without its router. */
export function useHashRoute() {
  const hash = useSyncExternalStore(subscribe, () => window.location.hash);
  const [view = '', query = ''] = hash.replace(/^#\/?/, '').split('?');
  return { view, params: new URLSearchParams(query) };
}
