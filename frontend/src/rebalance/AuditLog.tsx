import type { RebalanceLogEntry } from '../api/types';
import { Loaded } from '../shared/Loaded';

export function AuditLog({ data, error }: { data?: RebalanceLogEntry[]; error?: string }) {
  return (
    <section aria-label="Audit log">
      <h3>Audit log, latest 100</h3>
      <Loaded data={data} error={error} empty="No rebalances yet.">
        {(entries) => (
          <table className="qa-table">
            <thead>
              <tr>
                <th>Time</th>
                <th>Strategy</th>
                <th>Source</th>
                <th>Target</th>
                <th>Moved</th>
                <th>By</th>
                <th>Notes</th>
              </tr>
            </thead>
            <tbody>
              {entries.map((entry) => (
                <tr key={entry.id}>
                  <td>{new Date(entry.createdAt).toLocaleString()}</td>
                  <td>{entry.strategy}</td>
                  <td>{entry.sourceQueue ?? '—'}</td>
                  <td>{entry.targetQueue ?? '—'}</td>
                  <td>{entry.movedCount}</td>
                  <td>{entry.triggeredBy}</td>
                  <td>{entry.notes}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Loaded>
    </section>
  );
}
