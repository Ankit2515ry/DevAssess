import { act, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { clock, Countdown } from './Countdown';

beforeEach(() => void vi.useFakeTimers());
afterEach(() => void vi.useRealTimers());

const wait = (ms: number) => act(() => vi.advanceTimersByTime(ms));

test.each([
  [0, '00:00'],
  [-5000, '00:00'],
  [59_001, '01:00'],
  [3_599_000, '59:59'],
  [3_661_000, '1:01:01'],
])('%d ms is shown as %s', (ms, text) => {
  expect(clock(ms)).toBe(text);
});

test('warns 10 minutes and 1 minute before the end, although the clock of the computer is wrong', () => {
  vi.setSystemTime('2030-05-05T05:05:05Z'); // years after the server
  const onAlmostOver = vi.fn();
  const onOver = vi.fn();
  render(
    <Countdown
      session={{ serverTime: '2026-01-01T10:00:00Z', deadlineAt: '2026-01-01T10:11:00Z' }}
      receivedAt={Date.now()}
      onAlmostOver={onAlmostOver}
      onOver={onOver}
    />,
  );
  expect(screen.getByRole('timer')).toHaveTextContent('11:00');
  expect(screen.queryByRole('alert')).toBeNull();

  wait(61_000);
  expect(screen.getByRole('alert')).toHaveTextContent('Less than 10 minutes left.');
  act(() => screen.getByRole('button', { name: 'OK' }).click());
  expect(screen.queryByRole('alert')).toBeNull();

  wait(9 * 60_000);
  expect(screen.getByRole('alert')).toHaveTextContent('Less than 1 minute left.');
  expect(onAlmostOver).not.toHaveBeenCalled();

  wait(57_000);
  expect(onAlmostOver).toHaveBeenCalledTimes(1);
  expect(onOver).not.toHaveBeenCalled();
  wait(5_000);
  expect(onOver).toHaveBeenCalledTimes(1);
});
