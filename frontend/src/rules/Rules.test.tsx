import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test, vi } from 'vitest';
import type { Rule } from '../api/types';
import QueueAdminApp from '../app/QueueAdminApp';
import { fakeApi, Problem, type SentRequest } from '../test-api';

const FUNDED: Rule = {
  id: 'funded', name: 'Funded is terminal', evaluationOrder: 10, queueId: null, queueName: null, active: true,
  isProtected: true, isLocked: true, effectiveStartAt: null, effectiveEndAt: null, updatedBy: 'system',
  definition: { field: 'appStatus', op: 'EQ', value: 'FUNDED' },
};
const GAP: Rule = {
  ...FUNDED, id: 'gap', name: 'Funding: GAP', evaluationOrder: 60, queueId: 'q-gap', queueName: 'GAP_QUEUE',
  isProtected: false, isLocked: false,
  definition: {
    all: [{ field: 'appStatus', op: 'EQ', value: 'FUNDING' }, { field: 'openTasks', op: 'CONTAINS', value: 'GAP_STIP' }],
  },
};
const GAP_INPUT = {
  name: GAP.name, evaluationOrder: 60, queueId: 'q-gap', active: true, effectiveStartAt: null, effectiveEndAt: null,
  definition: GAP.definition,
};
const RESULT = {
  facts: { state: 'TX', appStatus: 'FUNDING', openTasks: ['GAP_STIP', 'X'], loanAmount: 20000, customerCountry: null },
  matchedRule: 'Funding: GAP', targetQueue: 'GAP_QUEUE',
  trace: [
    { ruleId: 'funded', ruleName: 'Funded is terminal', evaluationOrder: 10, outcome: 'NOT_MATCHED' },
    { ruleId: 'gap', ruleName: 'Funding: GAP', evaluationOrder: 60, outcome: 'MATCHED' },
  ],
};

function open(user: string, answers: Record<string, unknown> = {}) {
  localStorage.setItem('queue-admin-user', user);
  window.location.hash = '#/rules';
  const api = fakeApi({
    'GET /rules': [FUNDED, GAP],
    'GET /queues': [{ id: 'q-gap', name: 'GAP_QUEUE' }],
    ...answers,
  });
  render(<QueueAdminApp />);
  return api;
}

const changes = (requests: SentRequest[]) => requests.filter((request) => request.method !== 'GET');
const click = async (name: string) => userEvent.click(await screen.findByRole('button', { name }));

test('nothing can be changed without a name, and locked rules never', async () => {
  open('');
  await click('Open Funding: GAP');
  await screen.findByRole('form', { name: 'Rule' });
  for (const name of ['New rule', 'Save rule', 'Delete rule', 'Simulate', 'Switch off Funding: GAP']) {
    expect(screen.getByRole('button', { name })).toBeDisabled();
  }
  await userEvent.type(screen.getByLabelText('Your name'), 'sam{Enter}');
  const row = screen.getByRole('row', { name: /Funded is terminal Protected Locked Closes the application/ });
  expect(within(row).getByRole('button', { name: /Switch off/ })).toBeDisabled();
  await click('Open Funded is terminal');
  expect(screen.getByRole('button', { name: 'Save rule' })).toBeDisabled();
  expect(screen.getByRole('button', { name: 'Delete rule' })).toBeDisabled();
  expect(screen.getByLabelText('Value 1')).toBeDisabled();
  expect(screen.queryByLabelText(/Include the rule/)).not.toBeInTheDocument();
});

test('saving an unchanged rule sends the same definition', async () => {
  const { requests, answers } = open('sam', { 'PUT /rules/gap': new Problem(400, 'Order taken') });
  await click('Open Funding: GAP');
  await click('Save rule');
  expect(await screen.findByRole('alert')).toHaveTextContent('Order taken');
  answers['PUT /rules/gap'] = GAP;
  await click('Save rule');
  await waitFor(() => expect(screen.queryByRole('form', { name: 'Rule' })).not.toBeInTheDocument());
  expect(changes(requests).map((request) => request.body)).toEqual([GAP_INPUT, GAP_INPUT]);
});

test('switches a rule on or off and shows why it failed', async () => {
  const { requests, answers } = open('sam', { 'PUT /rules/gap': GAP });
  answers['GET /rules'] = () => [FUNDED, { ...GAP, active: changes(requests).length === 0 }];
  await click('Switch off Funding: GAP');
  answers['PUT /rules/gap'] = new Problem(400, 'Order taken');
  await click('Switch on Funding: GAP');
  expect(await screen.findByRole('alert')).toHaveTextContent('Order taken');
  expect(changes(requests).map((request) => request.body)).toEqual([{ ...GAP_INPUT, active: false }, GAP_INPUT]);
});

test('a nested rule can be built, simulated unsaved, and then created', async () => {
  const { requests } = open('sam', { 'POST /rules/simulate': RESULT, 'POST /rules': GAP });
  await click('New rule');
  await userEvent.type(await screen.findByLabelText('Name'), 'Big');
  await userEvent.type(screen.getByLabelText(/^Order/), '500');
  await userEvent.selectOptions(screen.getByLabelText('Target queue'), 'GAP_QUEUE');
  await userEvent.click(screen.getByLabelText('Active'));
  await userEvent.type(screen.getByLabelText('Value 1'), 'FUNDING');
  await click('Put 1 in a group');
  await click('Add group to 1');
  await userEvent.type(screen.getByLabelText('Value 1.2.1'), 'APPROVED');
  const definition = {
    all: [
      { field: 'appStatus', op: 'EQ', value: 'FUNDING' },
      { any: [{ field: 'appStatus', op: 'EQ', value: 'APPROVED' }] },
    ],
  };
  expect(JSON.parse(screen.getByLabelText('Generated JSON').textContent!)).toEqual(definition);

  await userEvent.type(screen.getByLabelText(/Application ID/), ' APP-1001 ');
  await click('Simulate');
  const result = await screen.findByRole('status');
  expect(result).toHaveTextContent('Target: GAP_QUEUE. Matched rule: Funding: GAP.');
  expect(result).toHaveTextContent('GAP_STIP, X');
  expect(within(result).getAllByRole('listitem')[0]).toHaveTextContent('10 Funded is terminal: NOT_MATCHED');
  await userEvent.click(screen.getByLabelText(/Include the rule/));
  await click('Simulate');
  await screen.findByRole('status');
  await click('Save rule');
  await waitFor(() => expect(screen.queryByRole('form', { name: 'Rule' })).not.toBeInTheDocument());

  const rule = {
    name: 'Big', evaluationOrder: 500, queueId: 'q-gap', active: false, effectiveStartAt: null, effectiveEndAt: null,
    definition,
  };
  expect(changes(requests).map(({ path, body }) => [path, body])).toEqual([
    ['/rules/simulate', { applicationId: 'APP-1001', rule }],
    ['/rules/simulate', { applicationId: 'APP-1001' }],
    ['/rules', rule],
  ]);
});

test('the simulator explains closing, fallback, errors and a changed order', async () => {
  const { answers } = open('sam', { 'POST /rules/simulate': {
      ...RESULT, facts: { ...RESULT.facts, loanAmount: 0 }, matchedRule: null, targetQueue: null,
    },
  });
  await userEvent.type(screen.getByLabelText(/Application ID/), 'APP-1');
  await click('Simulate');
  expect(await screen.findByRole('status')).toHaveTextContent(
    'Target: none, the application is closed. Matched rule: none, fallback.',
  );
  expect(screen.getByText('loanAmount').nextSibling).toHaveTextContent(/^0$/);
  answers['POST /rules/simulate'] = new Problem(404, 'No application APP-1');
  await click('Simulate');
  expect(await screen.findByRole('alert')).toHaveTextContent('No application APP-1');

  await click('Open Funding: GAP');
  expect(screen.queryByText(/You changed the order/)).not.toBeInTheDocument();
  await userEvent.type(await screen.findByLabelText(/^Order/), '1');
  expect(screen.getByText(/still takes part at order 60/)).toBeInTheDocument();
});

test('deleting asks first', async () => {
  const { requests } = open('sam', { 'DELETE /rules/gap': undefined });
  const confirm = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true);
  await click('Open Funding: GAP');
  await click('Delete rule');
  expect(changes(requests)).toHaveLength(0);
  await click('Delete rule');
  await waitFor(() => expect(screen.queryByRole('form', { name: 'Rule' })).not.toBeInTheDocument());
  expect(changes(requests)).toMatchObject([{ method: 'DELETE', path: '/rules/gap' }]);
  await click('Open Funding: GAP');
  await click('Close');
  expect(screen.queryByRole('form', { name: 'Rule' })).not.toBeInTheDocument();
  confirm.mockRestore();
});
