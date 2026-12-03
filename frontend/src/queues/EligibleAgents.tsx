import type { Agent } from '../api/types';
import { useLoad } from '../api/useLoad';
import { Loaded } from '../shared/Loaded';

/** Who qualifies for the queue as it is saved, not as it is being edited. */
export function EligibleAgents({ queueId }: { queueId: string }) {
  const agents = useLoad<Agent[]>(`/queues/${queueId}/eligible-agents`);
  return (
    <section aria-label="Eligible agents">
      <h3>Eligible agents, as saved</h3>
      <Loaded data={agents.data} error={agents.error} empty="No agent qualifies for this queue.">
        {(list) => (
          <table className="qa-table">
            <thead>
              <tr>
                <th>Agent</th>
                <th>Geography</th>
                <th>Skills</th>
              </tr>
            </thead>
            <tbody>
              {list.map((agent) => (
                <tr key={agent.id}>
                  <th scope="row">
                    {agent.agentCode} {agent.fullName}
                  </th>
                  <td>{agent.geography}</td>
                  <td>{agent.certifiedSkills.join(', ')}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Loaded>
    </section>
  );
}
