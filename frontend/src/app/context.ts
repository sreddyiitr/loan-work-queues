import { createContext, useContext } from 'react';
import { createApi, type Api } from '../api/client';

export interface AppContextValue {
  api: Api;
  /** Empty means read-only. */
  user: string;
}

export const AppContext = createContext<AppContextValue>({ api: createApi('/api/v1', ''), user: '' });

export function useApp(): AppContextValue {
  return useContext(AppContext);
}
