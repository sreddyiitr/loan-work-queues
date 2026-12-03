import type { Queue } from '../api/types';

interface Props {
  label: string;
  queues: Queue[];
  /** A queue ID, or empty. */
  value: string;
  onChange: (queueId: string) => void;
}

export function QueueSelect({ label, queues, value, onChange }: Props) {
  return (
    <label>
      {label}
      <select required value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">Choose a queue</option>
        {queues.map((queue) => (
          <option key={queue.id} value={queue.id}>
            {queue.name}
          </option>
        ))}
      </select>
    </label>
  );
}
