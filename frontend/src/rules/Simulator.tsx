import { useState, type FormEvent } from 'react';
import type { RuleInput, Simulation } from '../api/types';
import { useApp } from '../app/context';
import { ErrorMessage } from '../shared/ErrorMessage';
import { useAction } from '../shared/useAction';

interface Props {
  /** The rule being edited, which need not be saved. */
  draft?: RuleInput;
  /** The order under which the rule is saved, if it is. */
  savedOrder?: number;
}

export function Simulator({ draft, savedOrder }: Props) {
  const { api, user } = useApp();
  const simulating = useAction();
  const [applicationId, setApplicationId] = useState('');
  const [useDraft, setUseDraft] = useState(true);
  const [result, setResult] = useState<Simulation>();

  function submit(event: FormEvent) {
    event.preventDefault();
    setResult(undefined);
    void simulating.run(async () => {
      const rule = useDraft ? draft : undefined;
      setResult(await api.send<Simulation>('POST', '/rules/simulate', { applicationId: applicationId.trim(), rule }));
    });
  }

  return (
    <section aria-label="Simulator">
      <h3>Simulator</h3>
      <form className="qa-form" onSubmit={submit}>
        <label>
          Application ID, such as APP-1001
          <input required value={applicationId} onChange={(e) => setApplicationId(e.target.value)} />
        </label>
        {draft && (
          <>
            <label className="qa-check">
              <input type="checkbox" checked={useDraft} onChange={(e) => setUseDraft(e.target.checked)} />
              Include the rule as edited above
            </label>
            <p>It counts as active and replaces any rule with the same order.</p>
            {savedOrder !== undefined && savedOrder !== draft.evaluationOrder && (
              <p>You changed the order, so the saved version still takes part at order {savedOrder}.</p>
            )}
          </>
        )}
        <div className="qa-buttons">
          <button type="submit" disabled={!user || simulating.busy}>
            Simulate
          </button>
        </div>
      </form>
      <ErrorMessage text={simulating.error} />
      {result && <Result simulation={result} />}
    </section>
  );
}

function Result({ simulation: { facts, matchedRule, targetQueue, trace } }: { simulation: Simulation }) {
  return (
    <div role="status">
      <p>
        Target: <strong>{targetQueue ?? 'none, the application is closed'}</strong>. Matched rule:{' '}
        <strong>{matchedRule ?? 'none, fallback'}</strong>.
      </p>
      <dl className="qa-facts">
        {Object.entries(facts).map(([name, value]) => (
          <div key={name}>
            <dt>{name}</dt>
            <dd>{String((Array.isArray(value) ? value.join(', ') : value) ?? '') || '—'}</dd>
          </div>
        ))}
      </dl>
      <ol>
        {trace.map((step) => (
          <li key={step.evaluationOrder}>
            {step.evaluationOrder} {step.ruleName}: {step.outcome}
          </li>
        ))}
      </ol>
    </div>
  );
}
