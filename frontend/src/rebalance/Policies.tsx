import { useState } from 'react';
import type { Policy, Queue } from '../api/types';
import { useLoad } from '../api/useLoad';
import { useApp } from '../app/context';
import { Loaded } from '../shared/Loaded';
import { PolicyForm } from './PolicyForm';

export function Policies({ queues }: { queues: Queue[] }) {
  const { user } = useApp();
  const policies = useLoad<Policy[]>('/skill-relaxation-policies');
  const [open, setOpen] = useState<{ policy?: Policy }>();
  const name = (queueId: string) => queues.find((queue) => queue.id === queueId)?.name ?? queueId;

  return (
    <section aria-label="Relaxation policies">
      <h3>Relaxation policies</h3>
      <button type="button" disabled={!user} onClick={() => setOpen({})}>
        New policy
      </button>
      {open && (
        <PolicyForm
          key={open.policy?.id ?? 'new'}
          policy={open.policy}
          queues={queues}
          onSaved={async () => {
            await policies.reload();
            setOpen(undefined);
          }}
          onClose={() => setOpen(undefined)}
        />
      )}
      <Loaded data={policies.data} error={policies.error} empty="No policies">
        {(list) => (
          <table className="qa-table">
            <thead>
              <tr>
                <th>Source</th>
                <th>Fallback</th>
                <th>Trigger depth</th>
                <th>Geographies</th>
                <th>Active</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {list.map((policy) => (
                <tr key={policy.id}>
                  <th scope="row">{name(policy.sourceQueueId)}</th>
                  <td>{name(policy.fallbackQueueId)}</td>
                  <td>{policy.triggerDepthThreshold}</td>
                  <td>{policy.allowedGeographies.join(', ')}</td>
                  <td>{policy.active ? 'Yes' : 'No'}</td>
                  <td>
                    <button
                      type="button"
                      aria-label={`Open policy for ${name(policy.sourceQueueId)}`}
                      onClick={() => setOpen({ policy })}
                    >
                      Open
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Loaded>
    </section>
  );
}
