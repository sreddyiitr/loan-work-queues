import { useMemo, useState } from 'react';
import { createApi } from '../api/client';
import { Dashboard } from '../dashboard/Dashboard';
import { Queues } from '../queues/Queues';
import { Rebalance } from '../rebalance/Rebalance';
import { Rules } from '../rules/Rules';
import './app.css';
import { AppContext } from './context';
import { useHashRoute } from './useHashRoute';
import { storedUser, UserName } from './UserName';

const VIEWS = [
  { id: 'dashboard', title: 'Dashboard' },
  { id: 'queues', title: 'Queues' },
  { id: 'rules', title: 'Rules' },
  { id: 'rebalance', title: 'Rebalance' },
] as const;

/** The whole admin UI. Exposed to hosts as ./QueueAdminApp. */
export default function QueueAdminApp({ apiBase = '/api/v1' }: { apiBase?: string }) {
  const [user, setUser] = useState(storedUser);
  const context = useMemo(() => ({ api: createApi(apiBase, user), user }), [apiBase, user]);
  const route = useHashRoute();
  const current = VIEWS.find((view) => view.id === route.view) ?? VIEWS[0];

  return (
    <AppContext value={context}>
      <div className="qa-app">
        <header className="qa-header">
          <h1>Queue Admin</h1>
          <UserName user={user} onChange={setUser} />
        </header>
        <nav className="qa-nav" aria-label="Views">
          {VIEWS.map((view) => (
            <a key={view.id} href={`#/${view.id}`} aria-current={view === current ? 'page' : undefined}>
              {view.title}
            </a>
          ))}
        </nav>
        <main>
          <h2>{current.title}</h2>
          {current.id === 'dashboard' && <Dashboard />}
          {current.id === 'queues' && <Queues />}
          {current.id === 'rules' && <Rules />}
          {current.id === 'rebalance' && <Rebalance source={route.params.get('source') ?? ''} />}
        </main>
      </div>
    </AppContext>
  );
}
