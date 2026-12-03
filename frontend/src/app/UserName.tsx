import { useState, type FormEvent } from 'react';
import { ErrorMessage } from '../shared/ErrorMessage';

const STORAGE_KEY = 'queue-admin-user';
/** What an HTTP header can carry and the backend accepts. */
const VALID_NAME = /^[\x20-\x7e\xa0-\xff]{1,100}$/;

export function storedUser(): string {
  const name = localStorage.getItem(STORAGE_KEY) ?? '';
  return VALID_NAME.test(name) ? name : '';
}

export function UserName({ user, onChange }: { user: string; onChange: (user: string) => void }) {
  const [draft, setDraft] = useState('');
  const [error, setError] = useState<string>();

  function change(name: string) {
    localStorage.setItem(STORAGE_KEY, name);
    onChange(name);
    setDraft('');
    setError(undefined);
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    const name = draft.trim();
    if (VALID_NAME.test(name)) {
      change(name);
    } else {
      setError('Enter 1 to 100 characters from the Latin alphabet');
    }
  }

  if (user) {
    return (
      <p>
        Supervisor: <strong>{user}</strong>{' '}
        <button type="button" onClick={() => change('')}>
          Change name
        </button>
      </p>
    );
  }
  return (
    <form onSubmit={submit}>
      <p>Read-only. Enter your name to make changes.</p>
      <label>
        Your name <input value={draft} onChange={(e) => setDraft(e.target.value)} />
      </label>{' '}
      <button type="submit">Use name</button>
      <ErrorMessage text={error} />
    </form>
  );
}
