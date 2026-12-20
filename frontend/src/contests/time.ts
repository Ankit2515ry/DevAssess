import { useEffect, useState } from 'react';
import { clock } from '../session/Countdown';
import type { Contest } from './api';

const DAY = 86_400_000;

/**
 * The time of the server, moving on every second. It starts from the server's own answer, so a wrong
 * clock on this computer does not matter.
 */
export function useServerNow(serverTime: string | undefined, receivedAt: number) {
  const [, tick] = useState(0);
  useEffect(() => {
    const timer = setInterval(() => tick((n) => n + 1), 1000);
    return () => clearInterval(timer);
  }, []);
  return serverTime === undefined ? Date.now() : Date.parse(serverTime) + Date.now() - receivedAt;
}

export type Phase = 'CANCELLED' | 'BEFORE' | 'RUNNING' | 'OVER';

/** The times decide, not the status: the server changes the status some seconds later. */
export function phaseOf(contest: Pick<Contest, 'status' | 'startsAt' | 'endsAt'>, now: number): Phase {
  if (contest.status === 'CANCELLED') {
    return 'CANCELLED';
  }
  return now < Date.parse(contest.startsAt) ? 'BEFORE' : now < Date.parse(contest.endsAt) ? 'RUNNING' : 'OVER';
}

export const remaining = (ms: number) =>
  ms >= 2 * DAY ? `${Math.floor(ms / DAY)} days` : clock(ms);

export const when = (iso: string) => new Date(iso).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' });

export const minutesBetween = (from: string, to: string) => Math.round((Date.parse(to) - Date.parse(from)) / 60_000);
