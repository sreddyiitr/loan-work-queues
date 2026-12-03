import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, test } from 'vitest';
import { fakeApi } from '../test-api';
import QueueAdminApp from './QueueAdminApp';

beforeEach(() => void fakeApi({ 'GET /queues/metrics': [], 'GET /queues': [], 'GET /rules': [], 'GET /rebalance-audit-logs': [] }));

test('each view has its own URL, and unknown ones show the dashboard', async () => {
  window.location.hash = '#/nonsense';
  render(<QueueAdminApp />);
  expect(screen.getByRole('heading', { name: 'Dashboard' })).toBeInTheDocument();
  for (const title of ['Queues', 'Rules', 'Rebalance', 'Dashboard']) {
    await userEvent.click(screen.getByRole('link', { name: title }));
    expect(await screen.findByRole('heading', { name: title })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: title })).toHaveAttribute('aria-current', 'page');
    expect(window.location.hash).toBe(`#/${title.toLowerCase()}`);
  }
});

test('the name is checked, remembered and can be changed', async () => {
  const { unmount } = render(<QueueAdminApp />);
  expect(screen.getByText(/Read-only/)).toBeInTheDocument();
  await userEvent.type(screen.getByLabelText('Your name'), '名前');
  await userEvent.click(screen.getByRole('button', { name: 'Use name' }));
  expect(screen.getByRole('alert')).toHaveTextContent('Latin alphabet');

  await userEvent.clear(screen.getByLabelText('Your name'));
  await userEvent.type(screen.getByLabelText('Your name'), ' sam {Enter}');
  expect(screen.getByText('sam')).toBeInTheDocument();
  unmount();

  render(<QueueAdminApp />);
  expect(screen.getByText('sam')).toBeInTheDocument();
  await userEvent.click(screen.getByRole('button', { name: 'Change name' }));
  expect(screen.getByText(/Read-only/)).toBeInTheDocument();
});

test('an unusable stored name is ignored', () => {
  localStorage.setItem('queue-admin-user', '名前');
  render(<QueueAdminApp />);
  expect(screen.getByText(/Read-only/)).toBeInTheDocument();
});
