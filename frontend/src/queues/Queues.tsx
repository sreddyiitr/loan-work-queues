import { useState } from 'react';
import type { Queue } from '../api/types';
import { useLoad } from '../api/useLoad';
import { useApp } from '../app/context';
import { Loaded } from '../shared/Loaded';
import { EligibleAgents } from './EligibleAgents';
import { QueueForm } from './QueueForm';

export function Queues() {
  const { user } = useApp();
  const queues = useLoad<Queue[]>('/queues');
  /** The version makes the form and the agents start afresh after each save. */
  const [open, setOpen] = useState<{ queue?: Queue; version: number }>();

  function show(queue?: Queue) {
    setOpen((old) => ({ queue, version: (old?.version ?? 0) + 1 }));
  }

  return (
    <>
      <button type="button" disabled={!user} onClick={() => show()}>
        New queue
      </button>
      {open && (
        <div key={open.version} className="qa-panel">
          <QueueForm
            queue={open.queue}
            onSaved={async (saved) => {
              await queues.reload();
              show(saved);
            }}
            onDeleted={async () => {
              await queues.reload();
              setOpen(undefined);
            }}
            onClose={() => setOpen(undefined)}
          />
          {open.queue && <EligibleAgents queueId={open.queue.id} />}
        </div>
      )}
      <Loaded data={queues.data} error={queues.error} empty="No queues">
        {(list) => (
          <table className="qa-table">
            <thead>
              <tr>
                <th>Priority</th>
                <th>Queue</th>
                <th>Type</th>
                <th>Status</th>
                <th>Threshold</th>
                <th>Skills</th>
                <th>Geographies</th>
                <th>Changed by</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {list.map((queue) => (
                <tr key={queue.id}>
                  <td>{queue.priority}</td>
                  <th scope="row">{queue.name}</th>
                  <td>{queue.queueType}</td>
                  <td>{queue.status}</td>
                  <td>{queue.maxDepthThreshold}</td>
                  <td>{queue.requiredSkills.join(', ')}</td>
                  <td>{queue.allowedAgentGeographies.join(', ')}</td>
                  <td>{queue.updatedBy}</td>
                  <td>
                    <button type="button" aria-label={`Open ${queue.name}`} onClick={() => show(queue)}>
                      Open
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Loaded>
    </>
  );
}
