import { useEffect, useRef, useState } from 'react';
import type { Session } from './api';

const WARNINGS = [1, 10]; // minutes
const SAVE_BEFORE_MS = 3000;

interface Props {
  session: Pick<Session, 'deadlineAt' | 'serverTime'>;
  /** When this answer of the server arrived, on the clock of this computer. */
  receivedAt: number;
  /** Some seconds before the end: the last chance to store the open files. */
  onAlmostOver: () => void;
  onOver: () => void;
}

/**
 * The remaining time. The server decides when the time is over; this only shows it. It counts from
 * the server's time, so a wrong clock on this computer does not matter.
 */
export function Countdown({ session, receivedAt, onAlmostOver, onOver }: Props) {
  const left = () => Date.parse(session.deadlineAt!) - Date.parse(session.serverTime) - (Date.now() - receivedAt);
  const [, tick] = useState(0);
  const [dismissed, setDismissed] = useState(Infinity);
  const called = useRef({ almost: false, over: false });
  const ms = left();

  useEffect(() => {
    const timer = setInterval(() => tick((n) => n + 1), 500);
    return () => clearInterval(timer);
  }, []);
  useEffect(() => {
    if (ms <= SAVE_BEFORE_MS && !called.current.almost) {
      called.current.almost = true;
      onAlmostOver();
    }
    if (ms <= 0 && !called.current.over) {
      called.current.over = true;
      onOver();
    }
  });

  const warning = WARNINGS.find((minutes) => ms <= minutes * 60_000);
  return (
    <>
      <span role="timer" aria-label="Remaining time" className={warning ? 'timer warn' : 'timer'}>
        {clock(ms)}
      </span>
      {warning !== undefined && warning < dismissed && (
        <span role="alert" className="time-warning">
          {warning === 1 ? 'Less than 1 minute left.' : `Less than ${warning} minutes left.`}{' '}
          <button type="button" onClick={() => setDismissed(warning)}>
            OK
          </button>
        </span>
      )}
    </>
  );
}

export function clock(ms: number) {
  const seconds = Math.max(0, Math.ceil(ms / 1000));
  const two = (n: number) => String(n).padStart(2, '0');
  const hours = Math.floor(seconds / 3600);
  const rest = `${two(Math.floor(seconds / 60) % 60)}:${two(seconds % 60)}`;
  return hours ? `${hours}:${rest}` : rest;
}
