import type { ReactNode } from 'react';
import { ErrorMessage } from './ErrorMessage';

interface Props<T> {
  data?: T[];
  error?: string;
  /** Shown if the list is empty. */
  empty: string;
  children: (items: T[]) => ReactNode;
}

/** A list that may still be loading, be empty, or have failed to load or refresh. */
export function Loaded<T>({ data, error, empty, children }: Props<T>) {
  return (
    <>
      <ErrorMessage text={error} />
      {!data && !error && <p>Loading…</p>}
      {data && (data.length === 0 ? <p>{empty}</p> : children(data))}
    </>
  );
}
