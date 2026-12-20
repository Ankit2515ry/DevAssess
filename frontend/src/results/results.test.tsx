import { QueryClientProvider } from '@tanstack/react-query';
import { act, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, test, vi } from 'vitest';
import { createQueryClient } from '../api/queryClient';
import { Results } from './Results';

class FakeEventSource extends EventTarget {
  static open: FakeEventSource[] = [];
  closed = false;
  constructor(readonly url: string) {
    super();
    FakeEventSource.open.push(this);
  }
  close() {
    this.closed = true;
  }
}

const submission = (id: string, status: string, more: object = {}) => ({
  id,
  kind: 'MANUAL',
  source: 'USER',
  status,
  phase: null,
  failureReason: null,
  score: null,
  maxScore: null,
  submittedAt: '2026-01-01T10:00:00Z',
  ...more,
});
const details = (of: object, more: object = {}) => ({
  submission: of,
  outcome: null,
  categories: null,
  tests: [],
  buildLog: null,
  ignoredFiles: [],
  integrityWarning: false,
  ...more,
});
const graded = submission('b', 'GRADED', { score: 62.5, maxScore: 100 });

let answers: Record<string, unknown>;
beforeEach(() => {
  FakeEventSource.open = [];
  vi.stubGlobal('EventSource', FakeEventSource);
  vi.stubGlobal('fetch', async (url: string) =>
    url in answers
      ? new Response(JSON.stringify(answers[url]), { headers: { 'content-type': 'application/json' } })
      : new Response('{}', { status: 404, headers: { 'content-type': 'application/problem+json' } }),
  );
});

function show() {
  render(
    <QueryClientProvider client={createQueryClient(false)}>
      <Results sessionId="s1" />
    </QueryClientProvider>,
  );
}

test('follows the grading with events, then shows the points and only the names of hidden tests', async () => {
  answers = {
    '/api/v1/sessions/s1/submissions': { items: [submission('b', 'QUEUED')] },
    '/api/v1/submissions/b': details(submission('b', 'QUEUED')),
  };
  show();
  expect(await screen.findByText(/Waiting for a free grader/)).toBeVisible();
  const events = FakeEventSource.open.at(-1)!;
  expect(events.url).toBe('/api/v1/submissions/b/events');

  answers['/api/v1/submissions/b'] = details(submission('b', 'RUNNING', { phase: 'tests' }));
  act(() => void events.dispatchEvent(new Event('status')));
  expect(await screen.findByText('Running the hidden tests…')).toBeVisible();

  answers['/api/v1/submissions/b'] = details(graded, {
    outcome: 'COMPLETED',
    categories: { validation: { score: 42.5, max: 80 }, regression: { score: 20, max: 20 } },
    tests: [
      { name: 'Refuses long titles', hidden: true, category: 'validation', status: 'FAILED', durationMs: null, message: null },
      { name: 'Never ran', hidden: true, category: 'validation', status: 'MISSING', durationMs: null, message: null },
      { name: 'TodoApiTest#adds', hidden: false, category: 'regression', status: 'PASSED', durationMs: 5, message: null },
    ],
    ignoredFiles: ['src/test/java/TodoApiTest.java'],
  });
  act(() => void events.dispatchEvent(new Event('graded')));

  expect(await screen.findByText('62.5')).toBeVisible();
  expect(screen.getByRole('meter', { name: 'Validation' })).toHaveAttribute('value', '42.5');
  const hidden = within(screen.getByRole('list', { name: 'Hidden tests' }));
  expect(hidden.getByRole('img', { name: 'failed' })).toBeVisible();
  expect(hidden.getByRole('img', { name: 'did not run' })).toBeVisible();
  expect(screen.getByText('Changed files that were not graded: 1')).toBeVisible();
  expect(events.closed).toBe(true);
});

test('an older submission can be chosen, and a build error shows the output', async () => {
  answers = {
    '/api/v1/sessions/s1/submissions': { items: [graded, submission('a', 'GRADED', { score: 0, maxScore: 100 })] },
    '/api/v1/submissions/b': details(graded, { outcome: 'COMPLETED', buildLog: 'all good' }),
    '/api/v1/submissions/a': details(submission('a', 'GRADED', { score: 0, maxScore: 100 }), {
      outcome: 'BUILD_FAILED',
      buildLog: "';' expected",
    }),
  };
  show();
  expect(await screen.findByText('62.5')).toBeVisible();
  expect(screen.getByText('all good')).not.toBeVisible();

  await userEvent.selectOptions(screen.getByLabelText('Submission'), '1: 0 points');
  expect(await screen.findByText(/does not compile/)).toBeVisible();
  expect(screen.getByText("';' expected")).toBeVisible();
  expect(FakeEventSource.open).toHaveLength(0);
});

test('a rejected submission says why', async () => {
  const rejected = submission('b', 'REJECTED', { failureReason: 'The files are larger than 50 MB.' });
  answers = {
    '/api/v1/sessions/s1/submissions': { items: [rejected] },
    '/api/v1/submissions/b': details(rejected),
  };
  show();
  expect(await screen.findByRole('alert')).toHaveTextContent('Not submitted: The files are larger than 50 MB.');
});
