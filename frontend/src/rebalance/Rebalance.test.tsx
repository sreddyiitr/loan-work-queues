import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test } from 'vitest';
import type { RebalanceLogEntry, RebalanceResult } from '../api/types';
import QueueAdminApp from '../app/QueueAdminApp';
import { fakeApi, Problem, type SentRequest } from '../test-api';

const QUEUES = [
  { id: 'income', name: 'INCOME_QUEUE' },
  { id: 'general', name: 'GENERAL_QUEUE' },
];
const LOG: RebalanceLogEntry = {
  id: 'l1', runId: 'r1', strategy: 'SKILL_RELAXATION', sourceQueue: 'INCOME_QUEUE', targetQueue: 'GENERAL_QUEUE',
  movedCount: 18, triggeredBy: 'sam', notes: 'spike', createdAt: '2026-12-03T12:00:00Z',
};

function result(moved: number, dryRun: boolean): RebalanceResult {
  return {
    runId: dryRun ? null : 'r1', dryRun, movedCount: moved,
    moves: [{ sourceId: 'income', targetId: 'general', count: moved }],
    depths: [
      { queueId: 'income', queueName: 'INCOME_QUEUE', before: 60, after: 60 - moved },
      { queueId: 'general', queueName: 'GENERAL_QUEUE', before: 0, after: moved },
    ],
  };
}

function open(user: string, answers: Record<string, unknown> = {}) {
  localStorage.setItem('queue-admin-user', user);
  window.location.hash = '#/rebalance?source=income';
  const api = fakeApi({
    'GET /queues': QUEUES,
    'GET /rebalance-audit-logs': [],
    'GET /skill-relaxation-policies': [],
    // Between preview and run an agent took two items
    'POST /queues/rebalance': ({ body }: SentRequest) =>
      (body as { dryRun: boolean }).dryRun ? result(20, true) : result(18, false),
    ...answers,
  });
  render(<QueueAdminApp />);
  return api;
}

const bodies = (requests: SentRequest[]) =>
  requests.filter((request) => request.method !== 'GET').map((request) => request.body);
const click = async (name: string) => userEvent.click(await screen.findByRole('button', { name }));
const choose = async (label: string, option: string) =>
  userEvent.selectOptions(await screen.findByLabelText(label), option);

test('nothing can be previewed or run without a name', async () => {
  open('');
  expect(await screen.findByRole('button', { name: 'Preview' })).toBeDisabled();
  expect(screen.getByRole('button', { name: 'Run' })).toBeDisabled();
});

test('previews, runs what was previewed, and shows what really moved', async () => {
  const { requests, answers } = open('sam');
  expect(await screen.findByLabelText('Source')).toHaveValue('income');
  expect(await screen.findByText('No rebalances yet.')).toBeInTheDocument();
  await userEvent.type(screen.getByLabelText(/Notes/), ' spike ');
  expect(screen.getByRole('button', { name: 'Run' })).toBeDisabled();
  await click('Preview');
  const preview = await screen.findByRole('status', { name: 'Preview' });
  expect(preview).toHaveTextContent('20 from INCOME_QUEUE to GENERAL_QUEUE');
  expect(within(preview).getByRole('row', { name: 'INCOME_QUEUE 60 40' })).toBeInTheDocument();

  answers['GET /rebalance-audit-logs'] = [LOG, { ...LOG, id: 'l2', sourceQueue: null, targetQueue: null, notes: null }];
  await click('Run');
  expect(await screen.findByRole('status', { name: 'Result' })).toHaveTextContent('Done: 18 items moved');
  expect(await screen.findByRole('row', { name: /INCOME_QUEUE GENERAL_QUEUE 18 sam spike/ })).toBeInTheDocument();
  expect(screen.getByRole('row', { name: /— — 18 sam/ })).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Run' })).toBeDisabled();
  const request = { strategy: 'SKILL_RELAXATION', sourceQueueId: 'income', notes: 'spike' };
  expect(bodies(requests)).toEqual([{ ...request, dryRun: true }, { ...request, dryRun: false }]);
});

test('any change discards the preview, and so does a failed run', async () => {
  const { answers } = open('sam');
  await click('Preview');
  await screen.findByRole('status', { name: 'Preview' });
  await userEvent.type(screen.getByLabelText(/Notes/), 'x');
  expect(screen.queryByRole('status')).not.toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Run' })).toBeDisabled();

  await click('Preview');
  await screen.findByRole('status', { name: 'Preview' });
  answers['POST /queues/rebalance'] = new Problem(409, 'Queue is not available');
  await click('Run');
  expect(await screen.findByRole('alert')).toHaveTextContent('Queue is not available');
  expect(screen.getByRole('button', { name: 'Run' })).toBeDisabled();
  expect(screen.getByLabelText(/Notes/)).toHaveValue('x');
});

test('each strategy sends exactly its own inputs', async () => {
  const { requests } = open('sam');
  async function preview() {
    const before = bodies(requests).length;
    await click('Preview');
    await screen.findByRole('status', { name: 'Preview' });
    await waitFor(() => expect(bodies(requests)).toHaveLength(before + 1));
  }
  // Filled in first, so that leftovers would show in the other requests
  await choose('Strategy', 'MANUAL_TRANSFER');
  await choose('Target', 'GENERAL_QUEUE');
  await userEvent.type(screen.getByLabelText('Number of items'), '5');
  await preview();
  await userEvent.type(screen.getByLabelText(/US state/), 'tx');
  await preview();
  await choose('Strategy', 'LEAST_LOADED');
  expect(screen.queryByLabelText('Source')).not.toBeInTheDocument();
  await userEvent.click(screen.getByLabelText('GENERAL_QUEUE'));
  await userEvent.click(screen.getByLabelText('INCOME_QUEUE'));
  await preview();
  await choose('Strategy', 'OVERFLOW_SPILLOVER');
  await preview();
  await choose('Strategy', 'SKILL_RELAXATION');
  await choose('Source', 'GENERAL_QUEUE');
  expect(screen.queryByLabelText('Target')).not.toBeInTheDocument();
  await preview();

  const both = { sourceQueueId: 'income', targetQueueId: 'general' };
  expect(bodies(requests)).toEqual([
    { strategy: 'MANUAL_TRANSFER', ...both, count: 5, dryRun: true },
    { strategy: 'MANUAL_TRANSFER', ...both, count: 5, state: 'TX', dryRun: true },
    { strategy: 'LEAST_LOADED', queueIds: ['income', 'general'], dryRun: true },
    { strategy: 'OVERFLOW_SPILLOVER', ...both, dryRun: true },
    { strategy: 'SKILL_RELAXATION', sourceQueueId: 'general', dryRun: true },
  ]);
});
