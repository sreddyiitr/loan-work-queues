import { useState } from 'react';
import type { QueueMetrics } from '../api/types';
import { useLoad } from '../api/useLoad';
import { useApp } from '../app/context';
import { ErrorMessage } from '../shared/ErrorMessage';
import { Loaded } from '../shared/Loaded';
import { useAction } from '../shared/useAction';

const REFRESH_MS = 5000;

export function Dashboard() {
  const { api, user } = useApp();
  const metrics = useLoad<QueueMetrics[]>('/queues/metrics', REFRESH_MS);
  const seeding = useAction();
  const [published, setPublished] = useState<number>();

  function seed() {
    setPublished(undefined);
    void seeding.run(async () => {
      const result = await api.send<{ published: number }>('POST', '/admin/seed-test-data');
      setPublished(result.published);
      await metrics.reload();
    });
  }

  return (
    <>
      <button type="button" disabled={!user || seeding.busy} onClick={seed}>
        Seed 260 Test Events
      </button>
      <ErrorMessage text={seeding.error} />
      {published !== undefined && (
        <p role="status">{published} events published. The counts update as they are processed.</p>
      )}
      <Loaded data={metrics.data} error={metrics.error} empty="No queues">
        {(queues) => (
          <table className="qa-table">
            <thead>
              <tr>
                <th>Priority</th>
                <th>Queue</th>
                <th>Ready</th>
                <th>Threshold</th>
                <th>In progress</th>
                <th>Completed</th>
                <th>Relaxed</th>
                <th>Eligible agents</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {queues.map((queue) => (
                <tr key={queue.queueId}>
                  <td>{queue.priority}</td>
                  <th scope="row">
                    {queue.name} {queue.spike && <span className="qa-badge qa-spike">Spike</span>}
                  </th>
                  <td>{queue.ready}</td>
                  <td>{queue.maxDepthThreshold}</td>
                  <td>{queue.inProgress}</td>
                  <td>{queue.completed}</td>
                  <td>{queue.relaxed}</td>
                  <td>{queue.eligibleAgents}</td>
                  <td>
                    <a href={`#/rebalance?source=${queue.queueId}`} aria-label={`Rebalance ${queue.name}`}>
                      Rebalance
                    </a>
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
