import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test, vi } from 'vitest';
import type { Queue } from '../api/types';
import QueueAdminApp from '../app/QueueAdminApp';
import { fakeApi, Problem, type SentRequest } from '../test-api';

const GAP: Queue = {
  id: 'gap', name: 'GAP_VERIFICATION_QUEUE', queueType: 'SPECIALIST', priority: 50, status: 'ACTIVE',
  effectiveStartAt: '2026-01-15T18:30:15.123456Z', effectiveEndAt: null, maxDepthThreshold: 40,
  allowedAgentGeographies: ['US_EAST'], requiredSkills: ['GAP_STIP'], relaxable: false, system: true, updatedBy: 'system',
};
const OWN: Queue = { ...GAP, id: 'own', name: 'OWN_QUEUE', status: 'EXPIRED', effectiveStartAt: null, system: false };
const AGENT = {
  id: 'a', agentCode: 'AG-USE-5', fullName: 'Test Agent', geography: 'US_EAST', certifiedSkills: ['GAP_STIP', 'ID_VERIFICATION'],
  active: true,
};

function open(user: string, answers: Record<string, unknown> = {}) {
  localStorage.setItem('queue-admin-user', user);
  window.location.hash = '#/queues';
  const api = fakeApi({
    'GET /queues': [GAP, OWN],
    'GET /queues/gap/eligible-agents': [AGENT],
    'GET /queues/own/eligible-agents': [],
    ...answers,
  });
  render(<QueueAdminApp />);
  return api;
}

const changes = (requests: SentRequest[]) => requests.filter((request) => request.method !== 'GET');
const button = (name: string) => screen.getByRole('button', { name });

test('everything can be read but nothing changed without a name', async () => {
  open('');
  await userEvent.click(await screen.findByRole('button', { name: 'Open OWN_QUEUE' }));
  for (const name of ['New queue', 'Save queue', 'Delete queue']) {
    expect(button(name)).toBeDisabled();
  }
  expect(await screen.findByText('No agent qualifies for this queue.')).toBeInTheDocument();
});

test('creates a queue with dates sent as UTC, then shows who qualifies', async () => {
  const { requests } = open('sam', { 'POST /queues': { ...OWN, status: 'ACTIVE' } });
  await userEvent.click(button('New queue'));
  await userEvent.type(screen.getByLabelText('Name'), 'OWN_QUEUE');
  await userEvent.selectOptions(screen.getByLabelText('Type'), 'SPECIALIST');
  await userEvent.type(screen.getByLabelText(/Priority/), '5');
  await userEvent.type(screen.getByLabelText('Depth threshold'), '10');
  fireEvent.change(screen.getByLabelText(/Effective from/), { target: { value: '2026-07-01T08:00' } });
  fireEvent.change(screen.getByLabelText(/Effective until/), { target: { value: '2026-12-01T08:00' } });
  await userEvent.click(screen.getByLabelText('US_EAST'));
  await userEvent.click(screen.getByLabelText('US_WEST'));
  await userEvent.click(screen.getByLabelText('US_WEST'));
  await userEvent.click(screen.getByLabelText('GAP_STIP'));
  await userEvent.click(screen.getByLabelText('Skills may be relaxed'));
  await userEvent.click(button('Save queue'));

  expect(await screen.findByRole('region', { name: 'Eligible agents' })).toBeInTheDocument();
  expect(changes(requests)[0]!.body).toEqual({
    name: 'OWN_QUEUE', queueType: 'SPECIALIST', priority: 5, status: 'ACTIVE', maxDepthThreshold: 10,
    effectiveStartAt: '2026-07-01T13:00:00.000Z', effectiveEndAt: '2026-12-01T14:00:00.000Z',
    allowedAgentGeographies: ['US_EAST'], requiredSkills: ['GAP_STIP'], relaxable: true,
  });
});

test('a refused change shows the reason and keeps the input', async () => {
  const { requests, answers } = open('sam', { 'PUT /queues/gap': new Problem(409, 'Not allowed') });
  await userEvent.click(await screen.findByRole('button', { name: 'Open GAP_VERIFICATION_QUEUE' }));
  expect(await screen.findByRole('row', { name: /AG-USE-5 .*US_EAST GAP_STIP, ID_VERIFICATION/ })).toBeInTheDocument();
  expect(screen.getByLabelText('Name')).toBeDisabled();
  expect(screen.getByLabelText('Type')).toBeDisabled();
  expect(button('Delete queue')).toBeDisabled();
  expect(screen.getByLabelText(/Effective from/)).toHaveDisplayValue(/^2026-01-15T12:30:15/);

  await userEvent.clear(screen.getByLabelText(/Priority/));
  await userEvent.type(screen.getByLabelText(/Priority/), '7');
  await userEvent.click(button('Save queue'));
  expect(await screen.findByRole('alert')).toHaveTextContent('Not allowed');
  expect(screen.getByLabelText(/Priority/)).toHaveValue(7);

  answers['PUT /queues/gap'] = { ...GAP, priority: 7 };
  await userEvent.click(button('Save queue'));
  await waitFor(() => expect(screen.queryByRole('alert')).not.toBeInTheDocument());
  // The date was not touched, so it is sent back exactly as received
  const { id: _id, system: _system, updatedBy: _by, ...input } = GAP;
  expect(changes(requests)[1]!.body).toEqual({ ...input, priority: 7 });
  await userEvent.click(button('Close'));
  expect(screen.queryByRole('form', { name: 'Queue' })).not.toBeInTheDocument();
});

test('an expired queue needs a new status, and dates can be removed', async () => {
  const { requests } = open('sam', { 'PUT /queues/own': OWN });
  await userEvent.click(await screen.findByRole('button', { name: 'Open OWN_QUEUE' }));
  const form = within(screen.getByRole('form', { name: 'Queue' }));
  await userEvent.click(form.getByRole('button', { name: 'Save queue' }));
  expect(changes(requests)).toHaveLength(0);

  fireEvent.change(form.getByLabelText(/Effective until/), { target: { value: '2027-01-01T08:00' } });
  fireEvent.change(form.getByLabelText(/Effective until/), { target: { value: '' } });
  await userEvent.selectOptions(form.getByLabelText('Status'), 'INACTIVE');
  await userEvent.click(form.getByRole('button', { name: 'Save queue' }));
  await waitFor(() => expect(changes(requests)).toHaveLength(1));
  expect(changes(requests)[0]!.body).toMatchObject({ status: 'INACTIVE', effectiveEndAt: null });
});

test('deleting asks first', async () => {
  const { requests, answers } = open('sam', { 'DELETE /queues/own': undefined });
  const confirm = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true);
  await userEvent.click(await screen.findByRole('button', { name: 'Open OWN_QUEUE' }));
  await userEvent.click(button('Delete queue'));
  expect(changes(requests)).toHaveLength(0);

  answers['GET /queues'] = [GAP];
  await userEvent.click(button('Delete queue'));
  await waitFor(() => expect(screen.queryByRole('form', { name: 'Queue' })).not.toBeInTheDocument());
  expect(changes(requests)).toMatchObject([{ method: 'DELETE', path: '/queues/own' }]);
  expect(screen.queryByText('OWN_QUEUE')).not.toBeInTheDocument();
  confirm.mockRestore();
});
