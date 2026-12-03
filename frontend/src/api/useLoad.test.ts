import { act, renderHook, waitFor } from '@testing-library/react';
import { expect, test, vi } from 'vitest';
import { fakeApi, Problem } from '../test-api';
import { useLoad } from './useLoad';

test('keeps the last data when a refresh fails, and recovers', async () => {
  const { answers } = fakeApi({ 'GET /a': 1 });
  const { result } = renderHook(() => useLoad<number>('/a'));
  await waitFor(() => expect(result.current.data).toBe(1));

  answers['GET /a'] = new Problem(500, 'Broken');
  await act(() => result.current.reload());
  expect(result.current).toMatchObject({ data: 1, error: 'Broken' });

  answers['GET /a'] = 2;
  await act(() => result.current.reload());
  expect(result.current).toMatchObject({ data: 2, error: undefined });
});

test('ignores older answers and those for another path', async () => {
  const waiting: ((value: string) => void)[] = [];
  const { answers } = fakeApi({ 'GET /a': () => new Promise((resolve) => waiting.push(resolve)), 'GET /b': 'b' });
  const { result, rerender } = renderHook(({ path }) => useLoad<string>(path), {
    initialProps: { path: '/a' as string | null },
  });
  act(() => void result.current.reload());
  await waitFor(() => expect(waiting).toHaveLength(2));
  await act(async () => waiting[1]!('new'));
  await waitFor(() => expect(result.current.data).toBe('new'));
  await act(async () => waiting[0]!('old'));
  expect(result.current.data).toBe('new');

  act(() => void result.current.reload());
  await waitFor(() => expect(waiting).toHaveLength(3));
  rerender({ path: '/b' });
  expect(result.current.data).toBeUndefined();
  await waitFor(() => expect(result.current.data).toBe('b'));
  await act(async () => waiting[2]!('late'));
  expect(result.current.data).toBe('b');

  answers['GET /b'] = 'not asked';
  rerender({ path: null });
  await act(() => result.current.reload());
  expect(result.current.data).toBeUndefined();
});

test('polls only while the page is visible', async () => {
  vi.useFakeTimers();
  const { requests } = fakeApi({ 'GET /a': 1 });
  const hidden = vi.spyOn(document, 'hidden', 'get').mockReturnValue(false);
  const { unmount } = renderHook(() => useLoad('/a', 5000));
  await act(() => vi.advanceTimersByTimeAsync(10_000));
  expect(requests).toHaveLength(3);

  hidden.mockReturnValue(true);
  await act(() => vi.advanceTimersByTimeAsync(10_000));
  expect(requests).toHaveLength(3);

  hidden.mockReturnValue(false);
  await act(async () => void document.dispatchEvent(new Event('visibilitychange')));
  expect(requests).toHaveLength(4);
  unmount();
  await vi.advanceTimersByTimeAsync(10_000);
  expect(requests).toHaveLength(4);
  hidden.mockRestore();
});
