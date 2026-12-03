import { act, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test, vi } from 'vitest';
import type { QueueMetrics } from '../api/types';
import QueueAdminApp from '../app/QueueAdminApp';
import { fakeApi, Problem } from '../test-api';

function metrics(name: string, ready: number, maxDepthThreshold: number): QueueMetrics {
  return {
    queueId: `id-${name}`, name, priority: 10, ready, inProgress: 0, completed: 0, relaxed: 0, maxDepthThreshold,
    spike: ready > maxDepthThreshold, eligibleAgents: 3, eligibleByGeography: {}, eligibleBySkill: {},
  };
}

const SEEDED = [
  metrics('FRAUD_SPECIALIST_QUEUE', 15, 20),
  metrics('PROOF_OF_INCOME_QUEUE', 60, 40),
  metrics('PROOF_OF_RESIDENCE_QUEUE', 35, 25),
];

test('marks exactly the spiking queues and links to rebalancing without moving anything', async () => {
  const { requests } = fakeApi({ 'GET /queues/metrics': SEEDED });
  render(<QueueAdminApp />);
  expect(screen.getByText('Loading…')).toBeInTheDocument();
  const income = await screen.findByRole('row', { name: /PROOF_OF_INCOME_QUEUE/ });
  expect(within(income).getByText('60')).toBeInTheDocument();
  expect(screen.getAllByText('Spike').map((badge) => badge.closest('tr')!.textContent)).toEqual([
    expect.stringContaining('PROOF_OF_INCOME_QUEUE'),
    expect.stringContaining('PROOF_OF_RESIDENCE_QUEUE'),
  ]);

  await userEvent.click(screen.getByRole('link', { name: 'Rebalance PROOF_OF_INCOME_QUEUE' }));
  expect(await screen.findByRole('heading', { name: 'Rebalance' })).toBeInTheDocument();
  expect(window.location.hash).toBe('#/rebalance?source=id-PROOF_OF_INCOME_QUEUE');
  expect(requests.every((request) => request.method === 'GET')).toBe(true);
});

test('refreshes every 5 seconds', async () => {
  vi.useFakeTimers();
  const { answers } = fakeApi({ 'GET /queues/metrics': [] });
  render(<QueueAdminApp />);
  await act(() => vi.advanceTimersByTimeAsync(0));
  expect(screen.getByText('No queues')).toBeInTheDocument();
  answers['GET /queues/metrics'] = SEEDED;
  await act(() => vi.advanceTimersByTimeAsync(5000));
  expect(screen.getAllByText('Spike')).toHaveLength(2);
});

test('seeding needs a name, reports the count and shows errors', async () => {
  const { requests, answers } = fakeApi({
    'GET /queues/metrics': SEEDED,
    'POST /admin/seed-test-data': { published: 260 },
  });
  const { unmount } = render(<QueueAdminApp />);
  expect(screen.getByRole('button', { name: 'Seed 260 Test Events' })).toBeDisabled();
  unmount();

  localStorage.setItem('queue-admin-user', 'sam');
  render(<QueueAdminApp />);
  await userEvent.click(screen.getByRole('button', { name: 'Seed 260 Test Events' }));
  expect(await screen.findByRole('status')).toHaveTextContent('260 events published');
  expect(requests.find((request) => request.method === 'POST')!.headers).toEqual({
    'X-User': 'sam',
    'X-Role': 'SUPERVISOR',
  });

  answers['POST /admin/seed-test-data'] = new Problem(500, 'No SQS');
  await userEvent.click(screen.getByRole('button', { name: 'Seed 260 Test Events' }));
  expect(await screen.findByRole('alert')).toHaveTextContent('No SQS');
  expect(screen.queryByRole('status')).not.toBeInTheDocument();
});
