import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test } from 'vitest';
import type { Policy } from '../api/types';
import QueueAdminApp from '../app/QueueAdminApp';
import { GEOGRAPHIES } from '../shared/options';
import { fakeApi, Problem, type SentRequest } from '../test-api';

const POLICY: Policy = {
  id: 'p1', sourceQueueId: 'income', fallbackQueueId: 'general', allowedGeographies: ['US_EAST'],
  triggerDepthThreshold: 40, active: true,
};

function open(user: string, answers: Record<string, unknown> = {}) {
  localStorage.setItem('queue-admin-user', user);
  window.location.hash = '#/rebalance';
  const api = fakeApi({
    'GET /queues': [{ id: 'income', name: 'INCOME_QUEUE' }, { id: 'general', name: 'GENERAL_QUEUE' }],
    'GET /rebalance-audit-logs': [],
    'GET /skill-relaxation-policies': [POLICY, { ...POLICY, id: 'p2', sourceQueueId: 'general', fallbackQueueId: 'gone', active: false }],
    ...answers,
  });
  render(<QueueAdminApp />);
  return api;
}

const changes = (requests: SentRequest[]) => requests.filter((request) => request.method !== 'GET');
const click = async (name: string) => userEvent.click(await screen.findByRole('button', { name }));
const closed = () => waitFor(() => expect(screen.queryByRole('form', { name: 'Policy' })).not.toBeInTheDocument());

test('policies can be read but not changed without a name', async () => {
  open('');
  expect(await screen.findByRole('row', { name: /INCOME_QUEUE GENERAL_QUEUE 40 US_EAST Yes/ })).toBeInTheDocument();
  expect(screen.getByRole('row', { name: /GENERAL_QUEUE gone 40 US_EAST No/ })).toBeInTheDocument();
  await click('Open policy for INCOME_QUEUE');
  expect(screen.getByRole('button', { name: 'New policy' })).toBeDisabled();
  expect(screen.getByRole('button', { name: 'Save policy' })).toBeDisabled();
  await click('Close policy');
  await closed();
});

test('a policy can be switched off, and a refusal keeps the input', async () => {
  const { requests, answers } = open('sam', { 'PUT /skill-relaxation-policies/p1': new Problem(409, 'Not relaxable') });
  await click('Open policy for INCOME_QUEUE');
  await userEvent.clear(screen.getByLabelText('Trigger depth'));
  await userEvent.type(screen.getByLabelText('Trigger depth'), '30');
  await click('Save policy');
  expect(await screen.findByRole('alert')).toHaveTextContent('Not relaxable');
  expect(screen.getByLabelText('Trigger depth')).toHaveValue(30);

  answers['PUT /skill-relaxation-policies/p1'] = POLICY;
  await userEvent.click(screen.getByLabelText('Policy is active'));
  await click('Save policy');
  await closed();
  const { id: _id, ...input } = POLICY;
  expect(changes(requests).map((request) => request.body)).toEqual([
    { ...input, triggerDepthThreshold: 30 },
    { ...input, triggerDepthThreshold: 30, active: false },
  ]);
});

test('creates a policy', async () => {
  const { requests } = open('sam', { 'POST /skill-relaxation-policies': POLICY });
  await click('New policy');
  await userEvent.selectOptions(screen.getByLabelText('Relax work from'), 'INCOME_QUEUE');
  await userEvent.selectOptions(screen.getByLabelText('Fallback queue'), 'GENERAL_QUEUE');
  await userEvent.type(screen.getByLabelText('Trigger depth'), '25');
  await userEvent.click(screen.getByLabelText('APAC_OPS'));
  await click('Save policy');
  await closed();
  expect(changes(requests)).toMatchObject([
    {
      method: 'POST',
      path: '/skill-relaxation-policies',
      body: {
        sourceQueueId: 'income', fallbackQueueId: 'general', triggerDepthThreshold: 25, active: true,
        allowedGeographies: GEOGRAPHIES.filter((geography) => geography !== 'APAC_OPS'),
      },
    },
  ]);
});
