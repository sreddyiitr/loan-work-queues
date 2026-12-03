import { lazy, Suspense } from 'react';
import { createRoot } from 'react-dom/client';

const QueueAdminApp = lazy(() => import('queueAdmin/QueueAdminApp'));

createRoot(document.getElementById('root')!).render(
  <>
    <p>This line belongs to the test host.</p>
    <Suspense fallback="Loading remote">
      <QueueAdminApp />
    </Suspense>
  </>,
);
