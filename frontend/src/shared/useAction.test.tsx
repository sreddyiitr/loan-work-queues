import { act, render, renderHook, screen } from '@testing-library/react';
import { expect, test } from 'vitest';
import { ErrorMessage } from './ErrorMessage';
import { useAction } from './useAction';

test('keeps the error until the next attempt', async () => {
  const { result } = renderHook(() => useAction());
  await act(() => result.current.run(() => Promise.reject(new Error('No'))));
  expect(result.current).toMatchObject({ busy: false, error: 'No' });
  render(<ErrorMessage text={result.current.error} />);
  expect(screen.getByRole('alert')).toHaveTextContent('No');

  let finish = () => {};
  act(() => void result.current.run(() => new Promise((resolve) => (finish = resolve))));
  expect(result.current).toMatchObject({ busy: true, error: undefined });
  await act(async () => finish());
  expect(result.current.busy).toBe(false);
});
