import type { Queue, RebalanceLogEntry } from '../api/types';
import { useLoad } from '../api/useLoad';
import { Loaded } from '../shared/Loaded';
import { AuditLog } from './AuditLog';
import { Policies } from './Policies';
import { RebalanceWizard } from './RebalanceWizard';

/** The source comes from the dashboard's link, and is empty otherwise. */
export function Rebalance({ source }: { source: string }) {
  const queues = useLoad<Queue[]>('/queues');
  const log = useLoad<RebalanceLogEntry[]>('/rebalance-audit-logs');
  return (
    <>
      <Loaded data={queues.data} error={queues.error} empty="No queues">
        {(list) => (
          <>
            <RebalanceWizard key={source} queues={list} initialSource={source} onRun={log.reload} />
            <Policies queues={list} />
          </>
        )}
      </Loaded>
      <AuditLog data={log.data} error={log.error} />
    </>
  );
}
