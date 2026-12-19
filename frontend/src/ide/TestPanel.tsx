import { useEffect, useRef } from 'react';
import type { TestRun } from './tests';

export function TestPanel({ run, onRun }: { run: TestRun; onRun: () => void }) {
  const { result, output, running, error } = run;
  const log = useRef<HTMLPreElement>(null);
  useEffect(() => {
    if (log.current) {
      log.current.scrollTop = log.current.scrollHeight;
    }
  }, [output]);

  return (
    <div className="tests">
      <div className="toolbar">
        <button type="button" className="primary" onClick={onRun}>
          {running ? 'Start again' : 'Run tests'}
        </button>
        <span role="status">{summary(run)}</span>
      </div>
      {error && (
        <p role="alert" className="file-error">
          {error}
        </p>
      )}
      {result && result.tests.length > 0 && (
        <ul className="results" aria-label="Test results">
          {result.tests.map((test, index) => (
            <li key={index} className={test.status.toLowerCase()}>
              <span className="mark" role="img" aria-label={test.status.toLowerCase()}>
                {test.status === 'PASSED' ? '✓' : test.status === 'FAILED' ? '✗' : '–'}
              </span>
              <span>
                {test.name} <small>{test.suite.slice(test.suite.lastIndexOf('.') + 1)}</small>
                {test.message && <code className="message">{test.message}</code>}
              </span>
              <small>{test.durationMs} ms</small>
            </li>
          ))}
        </ul>
      )}
      {output && (
        <details open={!result || result.tests.length === 0}>
          <summary>Output</summary>
          <pre ref={log}>{output.replace(COLORS, '')}</pre>
        </details>
      )}
    </div>
  );
}

/** Programs mark colors with these invisible letters. */
const COLORS = /\x1b\[[0-9;?]*[A-Za-z]/g;

function summary({ running, result }: TestRun) {
  if (running) {
    return 'Running…';
  }
  if (!result) {
    return 'These tests are only for you. They do not change your score.';
  }
  if (result.outcome === 'TIMEOUT') {
    return 'Stopped after 5 minutes.';
  }
  if (result.outcome === 'ERROR') {
    return 'The tests could not be started. Please try again.';
  }
  if (result.tests.length === 0) {
    return 'No test ran. The output shows why, for example a compiler error.';
  }
  return `${result.passed} passed, ${result.failed} failed`;
}
