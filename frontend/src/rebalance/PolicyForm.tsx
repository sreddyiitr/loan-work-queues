import { useState, type FormEvent } from 'react';
import type { Policy, PolicyInput, Queue } from '../api/types';
import { useApp } from '../app/context';
import { CheckboxList } from '../shared/CheckboxList';
import { ErrorMessage } from '../shared/ErrorMessage';
import { GEOGRAPHIES } from '../shared/options';
import { QueueSelect } from '../shared/QueueSelect';
import { useAction } from '../shared/useAction';

interface Props {
  /** Missing for a new policy. */
  policy?: Policy;
  queues: Queue[];
  onSaved: () => Promise<void>;
  onClose: () => void;
}

export function PolicyForm({ policy, queues, onSaved, onClose }: Props) {
  const { api, user } = useApp();
  const saving = useAction();
  const [sourceQueueId, setSource] = useState(policy?.sourceQueueId ?? '');
  const [fallbackQueueId, setFallback] = useState(policy?.fallbackQueueId ?? '');
  const [allowedGeographies, setGeographies] = useState(policy?.allowedGeographies ?? GEOGRAPHIES);
  const [trigger, setTrigger] = useState(String(policy?.triggerDepthThreshold ?? ''));
  const [active, setActive] = useState(policy?.active ?? true);

  function submit(event: FormEvent) {
    event.preventDefault();
    const input: PolicyInput = {
      sourceQueueId,
      fallbackQueueId,
      allowedGeographies,
      triggerDepthThreshold: Number(trigger),
      active,
    };
    void saving.run(async () => {
      const path = '/skill-relaxation-policies';
      await (policy ? api.send('PUT', `${path}/${policy.id}`, input) : api.send('POST', path, input));
      await onSaved();
    });
  }

  return (
    <form className="qa-form qa-panel" aria-label="Policy" onSubmit={submit}>
      <QueueSelect label="Relax work from" queues={queues} value={sourceQueueId} onChange={setSource} />
      <QueueSelect label="Fallback queue" queues={queues} value={fallbackQueueId} onChange={setFallback} />
      <label>
        Trigger depth
        <input type="number" required min={1} value={trigger} onChange={(e) => setTrigger(e.target.value)} />
      </label>
      <CheckboxList
        legend="Policy geographies"
        options={GEOGRAPHIES}
        selected={allowedGeographies}
        onChange={setGeographies}
      />
      <label className="qa-check">
        <input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} />
        Policy is active
      </label>
      <ErrorMessage text={saving.error} />
      <div className="qa-buttons">
        <button type="submit" disabled={!user || saving.busy}>
          Save policy
        </button>
        <button type="button" onClick={onClose}>
          Close policy
        </button>
      </div>
    </form>
  );
}
