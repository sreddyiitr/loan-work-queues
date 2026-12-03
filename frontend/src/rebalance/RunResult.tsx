import type { RebalanceResult } from '../api/types';

/** A preview, or what a real run really moved. */
export function RunResult({ result }: { result: RebalanceResult }) {
  const name = (queueId: string) => result.depths.find((depth) => depth.queueId === queueId)?.queueName;
  return (
    <section role="status" aria-label={result.dryRun ? 'Preview' : 'Result'}>
      <h3>
        {result.dryRun
          ? `Preview: ${result.movedCount} items would move`
          : `Done: ${result.movedCount} items moved`}
      </h3>
      <ul>
        {result.moves.map((move) => (
          <li key={move.sourceId + move.targetId}>
            {move.count} from {name(move.sourceId)} to {name(move.targetId)}
          </li>
        ))}
      </ul>
      <table className="qa-table">
        <thead>
          <tr>
            <th>Queue</th>
            <th>Ready before</th>
            <th>Ready after</th>
          </tr>
        </thead>
        <tbody>
          {result.depths.map((depth) => (
            <tr key={depth.queueId}>
              <th scope="row">{depth.queueName}</th>
              <td>{depth.before}</td>
              <td>{depth.after}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}
