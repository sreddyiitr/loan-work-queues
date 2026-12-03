import { useState, type FormEvent } from 'react';
import type { Queue, Rule, RuleInput } from '../api/types';
import { useApp } from '../app/context';
import { DateField } from '../shared/DateField';
import { ErrorMessage } from '../shared/ErrorMessage';
import { useAction } from '../shared/useAction';
import { newCondition, parse, print, type Node } from './predicate';
import { RuleBuilder } from './RuleBuilder';
import { Simulator } from './Simulator';

interface Props {
  /** Missing for a new rule. The form works on a copy. */
  rule?: Rule;
  queues: Queue[];
  onDone: () => Promise<void>;
  onClose: () => void;
}

export function RuleForm({ rule, queues, onDone, onClose }: Props) {
  const { api, user } = useApp();
  const saving = useAction();
  const [name, setName] = useState(rule?.name ?? '');
  const [order, setOrder] = useState(String(rule?.evaluationOrder ?? ''));
  const [queueId, setQueueId] = useState(rule?.queueId ?? '');
  const [active, setActive] = useState(rule?.active ?? true);
  const [effectiveStartAt, setStart] = useState(rule?.effectiveStartAt ?? null);
  const [effectiveEndAt, setEnd] = useState(rule?.effectiveEndAt ?? null);
  const [node, setNode] = useState<Node>(() => (rule ? parse(rule.definition) : newCondition()));
  const locked = rule?.isLocked ?? false;
  const input: RuleInput = {
    name,
    evaluationOrder: Number(order),
    queueId: queueId || null,
    active,
    effectiveStartAt,
    effectiveEndAt,
    definition: print(node),
  };

  function submit(event: FormEvent) {
    event.preventDefault();
    void saving.run(async () => {
      await (rule ? api.send('PUT', `/rules/${rule.id}`, input) : api.send('POST', '/rules', input));
      await onDone();
    });
  }

  function remove(id: string) {
    if (window.confirm(`Delete ${name}?`)) {
      void saving.run(async () => {
        await api.send('DELETE', `/rules/${id}`);
        await onDone();
      });
    }
  }

  return (
    <div className="qa-panel">
      <form className="qa-form" aria-label="Rule" onSubmit={submit}>
        <h3>{rule ? rule.name : 'New rule'}</h3>
        {locked && <p>This rule is locked and cannot be changed.</p>}
        <fieldset className="qa-form qa-plain" disabled={locked}>
          <label>
            Name
            <input required maxLength={200} value={name} onChange={(e) => setName(e.target.value)} />
          </label>
          <label>
            Order (lowest is tried first)
            <input type="number" required min={1} value={order} onChange={(e) => setOrder(e.target.value)} />
          </label>
          <label>
            Target queue
            <select required value={queueId} onChange={(e) => setQueueId(e.target.value)}>
              <option value="">{locked ? 'None: closes the application' : 'Choose a queue'}</option>
              {queues.map((queue) => (
                <option key={queue.id} value={queue.id}>
                  {queue.name}
                </option>
              ))}
            </select>
          </label>
          <label className="qa-check">
            <input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} />
            Active
          </label>
          <DateField label="Effective from" value={effectiveStartAt} onChange={setStart} />
          <DateField label="Effective until" value={effectiveEndAt} onChange={setEnd} />
          <RuleBuilder node={node} onChange={setNode} />
        </fieldset>
        <details open>
          <summary>Generated JSON</summary>
          <pre aria-label="Generated JSON">{JSON.stringify(input.definition, null, 2)}</pre>
        </details>
        <ErrorMessage text={saving.error} />
        <div className="qa-buttons">
          <button type="submit" disabled={!user || saving.busy || locked}>
            Save rule
          </button>
          {rule && (
            <button type="button" disabled={!user || saving.busy || locked} onClick={() => remove(rule.id)}>
              Delete rule
            </button>
          )}
          <button type="button" onClick={onClose}>
            Close
          </button>
        </div>
      </form>
      {/* A locked rule cannot be edited, so there is no draft to try out */}
      <Simulator draft={locked ? undefined : input} savedOrder={rule?.evaluationOrder} />
    </div>
  );
}
