import { useState, type FormEvent } from 'react';
import type { Queue, RebalanceRequest, RebalanceResult, Strategy } from '../api/types';
import { useApp } from '../app/context';
import { CheckboxList } from '../shared/CheckboxList';
import { ErrorMessage } from '../shared/ErrorMessage';
import { QueueSelect } from '../shared/QueueSelect';
import { useAction } from '../shared/useAction';
import { STRATEGIES, toRequest, type RebalanceForm } from './request';
import { RunResult } from './RunResult';

interface Props {
  queues: Queue[];
  initialSource: string;
  onRun: () => Promise<void>;
}

export function RebalanceWizard({ queues, initialSource, onRun }: Props) {
  const { api, user } = useApp();
  const action = useAction();
  const [form, setForm] = useState<RebalanceForm>({
    strategy: 'SKILL_RELAXATION',
    sourceQueueId: initialSource,
    targetQueueId: '',
    queueIds: [],
    count: '',
    state: '',
    notes: '',
  });
  /** Kept with its request, so that a run does exactly what was previewed (FR-17). */
  const [preview, setPreview] = useState<{ request: RebalanceRequest; result: RebalanceResult }>();
  const [done, setDone] = useState<RebalanceResult>();
  const { strategy } = form;

  function update(change: Partial<RebalanceForm>) {
    setForm({ ...form, ...change });
    setPreview(undefined);
    setDone(undefined);
  }

  function showPreview(event: FormEvent) {
    event.preventDefault();
    const request = toRequest(form);
    setPreview(undefined);
    setDone(undefined);
    void action.run(async () => {
      const result = await api.send<RebalanceResult>('POST', '/queues/rebalance', { ...request, dryRun: true });
      setPreview({ request, result });
    });
  }

  function run(request: RebalanceRequest) {
    // Whatever happens, the depths may have changed, so another run needs another preview
    setPreview(undefined);
    void action.run(async () => {
      setDone(await api.send<RebalanceResult>('POST', '/queues/rebalance', { ...request, dryRun: false }));
      await onRun();
    });
  }

  return (
    <form className="qa-form qa-panel" aria-label="Rebalance" onSubmit={showPreview}>
      {/* Inputs are fixed while a request is under way, so its answer always belongs to them */}
      <fieldset className="qa-form qa-plain" disabled={action.busy}>
        <label>
          Strategy
          <select value={strategy} onChange={(e) => update({ strategy: e.target.value as Strategy })}>
            {Object.keys(STRATEGIES).map((name) => (
              <option key={name}>{name}</option>
            ))}
          </select>
        </label>
        <p>{STRATEGIES[strategy]}</p>
        {strategy === 'LEAST_LOADED' ? (
          <CheckboxList
            legend="Queues, two or more"
            options={queues.map((queue) => queue.name)}
            selected={queues.filter((queue) => form.queueIds.includes(queue.id)).map((queue) => queue.name)}
            onChange={(names) =>
              update({ queueIds: queues.filter((queue) => names.includes(queue.name)).map((queue) => queue.id) })
            }
          />
        ) : (
          <QueueSelect
            label="Source"
            queues={queues}
            value={form.sourceQueueId}
            onChange={(sourceQueueId) => update({ sourceQueueId })}
          />
        )}
        {(strategy === 'OVERFLOW_SPILLOVER' || strategy === 'MANUAL_TRANSFER') && (
          <QueueSelect
            label="Target"
            queues={queues}
            value={form.targetQueueId}
            onChange={(targetQueueId) => update({ targetQueueId })}
          />
        )}
        {strategy === 'MANUAL_TRANSFER' && (
          <>
            <label>
              Number of items
              <input
                type="number"
                required
                min={1}
                value={form.count}
                onChange={(e) => update({ count: e.target.value })}
              />
            </label>
            <label>
              US state, optional
              <input
                maxLength={2}
                pattern="[A-Z]{2}"
                title="Two letters, such as TX"
                value={form.state}
                onChange={(e) => update({ state: e.target.value.toUpperCase() })}
              />
            </label>
          </>
        )}
        <label>
          Notes, optional
          <input maxLength={500} value={form.notes} onChange={(e) => update({ notes: e.target.value })} />
        </label>
      </fieldset>
      <div className="qa-buttons">
        <button type="submit" disabled={!user || action.busy}>
          Preview
        </button>
        <button
          type="button"
          disabled={!user || action.busy || !preview}
          onClick={preview && (() => run(preview.request))}
        >
          Run
        </button>
      </div>
      <ErrorMessage text={action.error} />
      {preview && <RunResult result={preview.result} />}
      {done && <RunResult result={done} />}
    </form>
  );
}
