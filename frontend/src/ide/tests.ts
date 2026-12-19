import { useCallback, useEffect, useState } from 'react';
import { runVisibleTests } from '../session/api';
import type { ServerMessage, StreamClient } from './stream';

export type TestResult = Extract<ServerMessage, { type: 'test.result' }>;

export interface TestRun {
  runId: string | null;
  running: boolean;
  output: string;
  result: TestResult | null;
  error: string;
}

const NOTHING: TestRun = { runId: null, running: false, output: '', result: null, error: '' };

/** How a message from the server changes what we show. */
export function nextRun(run: TestRun, message: ServerMessage): TestRun {
  switch (message.type) {
    case 'ready':
      return { ...run, running: false }; // if tests are running, a test.output follows at once
    case 'test.output': {
      const same = run.runId === message.runId && !message.replay;
      return {
        runId: message.runId,
        running: true,
        output: (same ? run.output : '') + message.chunk,
        result: null,
        error: '',
      };
    }
    case 'test.result':
      return { ...run, runId: message.runId, running: false, result: message };
    default:
      return run;
  }
}

export function useTests(stream: StreamClient, sessionId: string, saveAll: () => Promise<void>) {
  const [run, setRun] = useState(NOTHING);
  useEffect(() => stream.onMessage((message) => setRun((previous) => nextRun(previous, message))), [stream]);
  const start = useCallback(async () => {
    setRun({ ...NOTHING, running: true });
    try {
      await saveAll();
      await runVisibleTests(sessionId);
    } catch (error) {
      setRun({ ...NOTHING, error: error instanceof Error ? error.message : 'Something went wrong.' });
    }
  }, [sessionId, saveAll]);
  return { run, start };
}
