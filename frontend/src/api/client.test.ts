import { expect, test, vi } from 'vitest';
import { fakeApi, Problem } from '../test-api';
import { createApi } from './client';

test('sends user, role and body only when there are any', async () => {
  const { requests } = fakeApi({ 'GET /queues': [1], 'POST /queues': { id: 'q' }, 'DELETE /queues/q': undefined });
  expect(await createApi('/api/v1', '').get('/queues')).toEqual([1]);
  const api = createApi('/api/v1', 'sam');
  expect(await api.send('POST', '/queues', { name: 'Q' })).toEqual({ id: 'q' });
  expect(await api.send('DELETE', '/queues/q')).toBeUndefined();

  const user = { 'X-User': 'sam', 'X-Role': 'SUPERVISOR' };
  expect(requests).toEqual([
    { method: 'GET', path: '/queues', headers: {}, body: undefined },
    { method: 'POST', path: '/queues', headers: { ...user, 'Content-Type': 'application/json' }, body: { name: 'Q' } },
    { method: 'DELETE', path: '/queues/q', headers: user, body: undefined },
  ]);
});

test('errors carry the message of the server if there is one', async () => {
  fakeApi({ 'GET /a': new Problem(409, 'Not allowed') });
  const api = createApi('/api/v1', '');
  await expect(api.get('/a')).rejects.toThrow('Not allowed');

  vi.stubGlobal('fetch', async () => new Response('<html>', { status: 502 }));
  await expect(api.get('/a')).rejects.toThrow('The request failed (502)');
  vi.stubGlobal('fetch', async () => new Response('{}', { status: 500 }));
  await expect(api.get('/a')).rejects.toThrow('The request failed (500)');
  vi.stubGlobal('fetch', () => Promise.reject(new TypeError()));
  await expect(api.get('/a')).rejects.toThrow('The server cannot be reached');
});
