import { useCallback, useEffect, useRef, useState } from 'react';
import { useApp } from '../app/context';

interface Loaded<T> {
  path: string | null;
  data?: T;
  error?: string;
}

/**
 * Loads a path, and again every pollMs while the page is visible. Null loads nothing. Answers that arrive out of
 * order are ignored, and the last data is kept if a refresh fails.
 */
export function useLoad<T>(path: string | null, pollMs?: number) {
  const { api } = useApp();
  const [state, setState] = useState<Loaded<T>>({ path });
  const started = useRef(0);
  const applied = useRef(0);

  const reload = useCallback(async () => {
    if (path === null) {
      return;
    }
    const request = ++started.current;
    let result: Loaded<T>;
    try {
      result = { path, data: await api.get<T>(path) };
    } catch (e) {
      result = { path, error: (e as Error).message };
    }
    if (request > applied.current) {
      applied.current = request;
      setState((old) => (result.error && old.path === path ? { ...old, error: result.error } : result));
    }
  }, [api, path]);

  useEffect(() => {
    void reload();
    return () => {
      applied.current = started.current; // answers still under way are for an old path
    };
  }, [reload]);

  useEffect(() => {
    if (!pollMs) {
      return;
    }
    const refresh = () => {
      if (!document.hidden) {
        void reload();
      }
    };
    const timer = setInterval(refresh, pollMs);
    document.addEventListener('visibilitychange', refresh);
    return () => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', refresh);
    };
  }, [reload, pollMs]);

  const current = state.path === path ? state : { path };
  return { data: current.data, error: current.error, reload };
}
