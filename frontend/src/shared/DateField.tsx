interface Props {
  label: string;
  /** UTC, as the backend sends it. */
  value: string | null;
  onChange: (value: string | null) => void;
}

/** Entered in local time, kept in UTC. A date that is not touched keeps its exact value. */
export function DateField({ label, value, onChange }: Props) {
  return (
    <label>
      {label} (local time)
      <input
        type="datetime-local"
        step="1"
        value={value ? toLocal(value) : ''}
        onChange={(e) => onChange(e.target.value ? new Date(e.target.value).toISOString() : null)}
      />
    </label>
  );
}

function toLocal(utc: string): string {
  const date = new Date(utc);
  const pad = (value: number, length = 2) => String(value).padStart(length, '0');
  return (
    `${pad(date.getFullYear(), 4)}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}` +
    `T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
  );
}
