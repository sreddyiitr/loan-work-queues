import { useState, type FormEvent } from 'react';
import type { Queue, QueueInput } from '../api/types';
import { useApp } from '../app/context';
import { CheckboxList } from '../shared/CheckboxList';
import { DateField } from '../shared/DateField';
import { ErrorMessage } from '../shared/ErrorMessage';
import { GEOGRAPHIES, QUEUE_TYPES, SKILLS } from '../shared/options';
import { useAction } from '../shared/useAction';

interface Props {
  /** Missing for a new queue. The form works on a copy, so refreshing the list never overwrites input. */
  queue?: Queue;
  onSaved: (queue: Queue) => Promise<void>;
  onDeleted: () => Promise<void>;
  onClose: () => void;
}

export function QueueForm({ queue, onSaved, onDeleted, onClose }: Props) {
  const { api, user } = useApp();
  const saving = useAction();
  const [name, setName] = useState(queue?.name ?? '');
  const [queueType, setQueueType] = useState(queue?.queueType ?? 'STANDARD');
  const [priority, setPriority] = useState(String(queue?.priority ?? ''));
  // EXPIRED hides whether the queue was active, so the user has to choose again
  const [status, setStatus] = useState(queue?.status === 'EXPIRED' ? '' : (queue?.status ?? 'ACTIVE'));
  const [effectiveStartAt, setStart] = useState(queue?.effectiveStartAt ?? null);
  const [effectiveEndAt, setEnd] = useState(queue?.effectiveEndAt ?? null);
  const [threshold, setThreshold] = useState(String(queue?.maxDepthThreshold ?? ''));
  const [allowedAgentGeographies, setGeographies] = useState(queue?.allowedAgentGeographies ?? []);
  const [requiredSkills, setSkills] = useState(queue?.requiredSkills ?? []);
  const [relaxable, setRelaxable] = useState(queue?.relaxable ?? false);
  const system = queue?.system ?? false;

  function submit(event: FormEvent) {
    event.preventDefault();
    const input: QueueInput = {
      name,
      queueType,
      priority: Number(priority),
      status,
      effectiveStartAt,
      effectiveEndAt,
      maxDepthThreshold: Number(threshold),
      allowedAgentGeographies,
      requiredSkills,
      relaxable,
    };
    void saving.run(async () => {
      const saved = queue
        ? await api.send<Queue>('PUT', `/queues/${queue.id}`, input)
        : await api.send<Queue>('POST', '/queues', input);
      await onSaved(saved);
    });
  }

  function remove(id: string) {
    if (window.confirm(`Delete ${name}?`)) {
      void saving.run(async () => {
        await api.send('DELETE', `/queues/${id}`);
        await onDeleted();
      });
    }
  }

  return (
    <form className="qa-form" aria-label="Queue" onSubmit={submit}>
      <h3>{queue ? queue.name : 'New queue'}</h3>
      {system && <p>This is a seeded queue: its name and type are fixed, and it cannot be deleted.</p>}
      <label>
        Name
        <input required maxLength={100} disabled={system} value={name} onChange={(e) => setName(e.target.value)} />
      </label>
      <label>
        Type
        <select disabled={system} value={queueType} onChange={(e) => setQueueType(e.target.value)}>
          {QUEUE_TYPES.map((type) => (
            <option key={type}>{type}</option>
          ))}
        </select>
      </label>
      <label>
        Priority (1 is highest)
        <input type="number" required min={1} value={priority} onChange={(e) => setPriority(e.target.value)} />
      </label>
      <label>
        Status
        <select required value={status} onChange={(e) => setStatus(e.target.value)}>
          {status === '' && <option value="">Expired: choose</option>}
          <option>ACTIVE</option>
          <option>INACTIVE</option>
        </select>
      </label>
      <label>
        Depth threshold
        <input type="number" required min={1} value={threshold} onChange={(e) => setThreshold(e.target.value)} />
      </label>
      <DateField label="Effective from" value={effectiveStartAt} onChange={setStart} />
      <DateField label="Effective until" value={effectiveEndAt} onChange={setEnd} />
      <CheckboxList
        legend="Allowed geographies"
        options={GEOGRAPHIES}
        selected={allowedAgentGeographies}
        onChange={setGeographies}
      />
      <CheckboxList legend="Required skills" options={SKILLS} selected={requiredSkills} onChange={setSkills} />
      <label className="qa-check">
        <input type="checkbox" checked={relaxable} onChange={(e) => setRelaxable(e.target.checked)} />
        Skills may be relaxed
      </label>
      <ErrorMessage text={saving.error} />
      <div className="qa-buttons">
        <button type="submit" disabled={!user || saving.busy}>
          Save queue
        </button>
        {queue && (
          <button type="button" disabled={!user || saving.busy || system} onClick={() => remove(queue.id)}>
            Delete queue
          </button>
        )}
        <button type="button" onClick={onClose}>
          Close
        </button>
      </div>
    </form>
  );
}
