import { QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { beforeEach, expect, test, vi } from 'vitest';
import { createQueryClient } from '../api/queryClient';
import { App } from '../App';
import type { ReplayEvent } from './api';
import { describeEvent, duration, Replay } from './replay';

vi.mock('./ReplayText', () => ({ default: ({ text }: { text: string }) => <pre data-testid="code">{text}</pre> }));
vi.mock('../ide/TextDiff', () => ({
  TextDiff: ({ original, modified }: { original: string; modified: string }) => <pre>{`${original} => ${modified}`}</pre>,
}));
beforeEach(() => {
  vi.stubGlobal('EventSource', class extends EventTarget {
    close() {}
  });
});

const at = (second: number) => new Date(Date.parse('2026-01-01T10:00:00Z') + second * 1000).toISOString();
const events: ReplayEvent[] = [
  { at: at(0), type: 'SNAPSHOT', path: 'src/A.java', text: 'class A' },
  { at: at(10), type: 'EDIT', path: 'src/A.java', ops: [{ from: 7, len: 0, text: ' {}' }] },
  { at: at(20), type: 'TERMINAL', text: 'mvn test', data: { terminal: '1' } },
  { at: at(60), type: 'EDIT', path: 'src/A.java', pasted: true, ops: [{ from: 9, len: 0, text: 'x'.repeat(600) }] },
];
const submission = (more: object = {}) => ({
  submission: { id: 'sub1', kind: 'FINAL', source: 'USER', status: 'GRADED', score: 70, maxScore: 100, submittedAt: at(70) },
  graderRevision: 1,
  integrityFlags: [],
  similar: [{ submissionId: 'x', sessionId: 's2', userId: 'u2', percent: 91 }],
  ...more,
});
const session = {
  session: {
    id: 's1', userId: 'u1', mode: 'CONTEST', challengeSlug: 'todo', stackProfile: 'java@1', contestSlug: 'cup',
    createdAt: at(0), startedAt: at(0), endedAt: at(80),
  },
  userName: 'Asha',
};

function open(path: string, answers: Record<string, unknown>, roles = ['ADMIN']) {
  const sent: string[] = [];
  const known: Record<string, unknown> = {
    'GET /api/v1/me': { id: '1', displayName: 'Ben', email: null, roles },
    ...answers,
  };
  vi.stubGlobal('fetch', async (url: string, init?: RequestInit) => {
    const key = `${init?.method ?? 'GET'} ${url}`;
    sent.push(`${key} ${init?.body ?? ''}`.trim());
    const answer = known[key];
    return answer === undefined
      ? new Response(JSON.stringify({ detail: `no ${key}` }), { status: 503, headers: { 'content-type': 'application/problem+json' } })
      : answer === 'nothing'
        ? new Response(null, { status: 202 })
        : Response.json(answer);
  });
  render(
    <QueryClientProvider client={createQueryClient(false)}>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return sent;
}

const reviewAnswers = {
  'GET /api/v1/review/sessions/s1': session,
  'GET /api/v1/review/sessions/s1/timeline': { events: events.slice(0, 2), next: '5.0' },
  'GET /api/v1/review/sessions/s1/timeline?cursor=5.0': { events: events.slice(2), next: null },
  'GET /api/v1/review/sessions/s1/integrity': [{ type: 'LARGE_PASTE', at: at(60), path: 'src/A.java', amount: 600 }],
  'GET /api/v1/review/sessions/s1/submissions': [submission()],
  'GET /api/v1/review/sessions/s1/assistant/messages': [
    { id: 'm1', role: 'USER', content: 'What is wrong?', createdAt: at(30) },
    { id: 'm2', role: 'TOOL', content: 'src/A.java', createdAt: at(31) },
    { id: 'm3', role: 'ASSISTANT', content: 'What happens with an empty title?', createdAt: at(32) },
  ],
};

test('shows the chat with the tutor', async () => {
  open('/admin/reviews/s1', reviewAnswers);
  const chat = await screen.findByRole('region', { name: 'Tutor' });
  expect(await within(chat).findByText('What is wrong?')).toBeVisible();
  expect(chat).toHaveTextContent('Asha');
  expect(chat).toHaveTextContent('The tutor read src/A.java');
  expect(describeEvent({ at: at(30), type: 'AI_EXCHANGE', text: 'What is wrong?' })).toBe('Asked the tutor: What is wrong?');
});

test('the replay shows the code at every moment', async () => {
  open('/admin/reviews/s1', reviewAnswers);
  const code = await screen.findByTestId('code');
  expect(code).toHaveTextContent(/^class A$/);
  const slider = screen.getByRole('slider', { name: 'Moment in the session' });
  fireEvent.change(slider, { target: { value: String(Date.parse(at(30))) } });
  expect(await screen.findByText('class A {}')).toBeVisible();
  expect(within(screen.getByRole('list', { name: 'What happened' })).getByText(/\$ mvn test/)).toBeVisible();

  // The signal goes to its moment
  const noticeable = screen.getByRole('region', { name: 'Noticeable' });
  expect(noticeable).toHaveTextContent('600 characters pasted into src/A.java');
  expect(noticeable).toHaveTextContent('91 % of the code is also in a submission of another person');
  await userEvent.click(within(noticeable).getByRole('button'));
  expect(screen.getByTestId('code').textContent).toHaveLength(610);
  fireEvent.change(slider, { target: { value: String(Date.parse(at(0))) } });
  expect(screen.getByTestId('code')).toHaveTextContent(/^class A$/);
});

test('playing reaches the end and stops', async () => {
  open('/admin/reviews/s1', reviewAnswers);
  await userEvent.click(await screen.findByRole('button', { name: 'Play' }));
  expect(screen.getByRole('button', { name: 'Pause' })).toBeVisible();
  expect(await screen.findByRole('button', { name: 'Play' }, { timeout: 3000 })).toBeVisible();
  expect(screen.getByTestId('code').textContent).toHaveLength(610);
});

test('a submission: details, code, and grading again only with a reason', async () => {
  const sent = open('/admin/reviews/s1', {
    ...reviewAnswers,
    'GET /api/v1/review/submissions/sub1': {
      overview: submission(),
      resultAttempt: 1,
      outcome: 'COMPLETED',
      tests: [{ testId: 't', displayName: 'rejects an empty title', visibility: 'HIDDEN', category: 'x', status: 'FAILED', durationMs: 1, message: 'expected 400' },
        { testId: 'c', displayName: 'Canary', visibility: 'CANARY', category: null, status: 'FAILED', durationMs: 1, message: 'has to fail' }],
      buildLog: null,
      ignoredFiles: [],
      attempts: [{ attempt: 1, graderRevision: 1, outcome: 'COMPLETED', score: 70, maxScore: 100, startedAt: at(71), finishedAt: at(75) }],
      regrades: [],
    },
    'GET /api/v1/review/submissions/sub1/changes': [{ path: 'src/A.java', change: 'MODIFIED', before: 'old', after: 'new', binary: false }],
    'POST /api/v1/admin/submissions/sub1:regrade': 'nothing',
  });
  await userEvent.click(await screen.findByRole('button', { name: 'Details' }));
  expect(await screen.findByText('expected 400')).toBeVisible();
  expect(screen.getByText('failed, as it must')).toHaveClass('good');
  expect(sent.some((r) => r.includes('/changes'))).toBe(false); // it is logged, so only on request
  await userEvent.click(screen.getByRole('button', { name: 'Show the changes' }));
  expect(await screen.findByText('old => new')).toBeVisible();

  const again = screen.getByRole('button', { name: 'Grade again' });
  await userEvent.type(screen.getByLabelText('Reason'), '   ');
  expect(again).toBeDisabled();
  await userEvent.type(screen.getByLabelText('Reason'), 'a test was wrong');
  await userEvent.click(again);
  expect(await screen.findByText('The submissions are graded again now.')).toBeVisible();
  expect(sent).toContain('POST /api/v1/admin/submissions/sub1:regrade {"reason":"a test was wrong"}');
  // Loading the recording is logged too, so it must not happen again
  expect(sent.filter((r) => r.endsWith('/timeline'))).toHaveLength(1);
});

test('the list works without the results', async () => {
  open('/admin/reviews?contest=cup', { 'GET /api/v1/review/sessions?contest=cup': [session] });
  expect(await screen.findByText('Asha')).toBeVisible();
  expect(screen.getByRole('link', { name: 'Review Asha, todo' })).toHaveAttribute('href', '/admin/reviews/s1');
});

test('grading a whole challenge again, and the audit log', async () => {
  const sent = open('/admin/regrades', {
    'GET /api/v1/admin/graded-versions': [
      { version: { challengeVersionId: 'v1', slug: 'todo', stackProfile: 'java@1', submissions: 4, oldestRevision: 1 }, latestRevision: 2, outdated: true },
      { version: { challengeVersionId: 'v2', slug: 'shop', stackProfile: 'java@1', submissions: 1, oldestRevision: 1 }, latestRevision: 1, outdated: false },
    ],
    'GET /api/v1/admin/regrades': [{ id: 'r1', slug: 'todo', reason: 'typo', requestedAt: at(0), total: 4, done: 4, failed: 0, changed: 2 }],
    'POST /api/v1/admin/regrades': 'nothing',
    'GET /api/v1/admin/audit': [
      { id: 'a1', at: at(0), service: 's', actorId: '1', actorName: 'Ben', action: 'RECORDING_VIEWED', target: 'session/s1', reason: null, details: {} },
    ],
  });
  await userEvent.click(await screen.findByRole('button', { name: 'Grade again…' }));
  await userEvent.type(screen.getByLabelText('Reason'), 'wrong test');
  await userEvent.click(screen.getByRole('button', { name: 'Grade all again' }));
  await vi.waitFor(() =>
    expect(sent).toContain('POST /api/v1/admin/regrades {"challengeVersionId":"v1","reason":"wrong test"}'),
  );
  expect(screen.getByText('4 of 4')).toBeVisible();
  await userEvent.click(screen.getByRole('link', { name: 'Audit log' }));
  expect(await screen.findByText(/looked at a recording/)).toBeVisible();
});

test('other people do not get these pages', async () => {
  const sent = open('/admin/reviews', {}, []);
  expect(await screen.findByText('Page not found')).toBeVisible();
  expect(sent.some((r) => r.includes('/review/'))).toBe(false);
});

test('going back in a long recording gives the same text as going forward', () => {
  let text = '';
  const long: ReplayEvent[] = [{ at: at(0), type: 'SNAPSHOT', path: 'a', text }];
  const states = ['', text];
  for (let i = 0; i < 1000; i++) {
    const from = (i * 7) % (text.length + 1);
    long.push({ at: at(i), type: 'EDIT', path: 'a', ops: [{ from, len: 0, text: `${i}` }] });
    text = text.slice(0, from) + i + text.slice(from);
    states.push(text);
  }
  const replay = new Replay(long);
  for (const count of [1001, 5, 400, 401, 399, 1000, 200, 1]) {
    expect(replay.at(count).get('a')).toBe(states[count]);
  }
  expect(replay.at(0).size).toBe(0);
  expect(replay.countAt(Date.parse(at(500)))).toBe(502);
});

test('words for events', () => {
  expect(describeEvent(events[1]!)).toBeNull();
  expect(describeEvent(events[3]!)).toBe('Pasted 600 characters into src/A.java');
  expect(describeEvent({ at: at(0), type: 'TESTS', data: { outcome: 'FINISHED', passed: '3', failed: '1' } })).toBe(
    'Ran the visible tests: 3 passed, 1 failed',
  );
  expect([duration(5), duration(65), duration(3700)]).toEqual(['5 s', '1 min 5 s', '1 h 1 min']);
});
