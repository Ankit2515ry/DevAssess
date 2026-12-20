import { QueryClientProvider } from '@tanstack/react-query';
import { act, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { beforeEach, expect, test, vi } from 'vitest';
import { App } from '../App';
import { createQueryClient } from '../api/queryClient';
import { toSlug } from './NewContestPage';
import { phaseOf, remaining } from './time';

class FakeEventSource extends EventTarget {
  static open: FakeEventSource[] = [];
  constructor(readonly url: string) {
    super();
    FakeEventSource.open.push(this);
  }
  close() {
    FakeEventSource.open = FakeEventSource.open.filter((source) => source !== this);
  }
}
beforeEach(() => {
  FakeEventSource.open = [];
  vi.stubGlobal('EventSource', FakeEventSource);
});

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': status < 400 ? 'application/json' : 'application/problem+json' },
  });
const inSeconds = (seconds: number) => new Date(Date.now() + seconds * 1000).toISOString();
const contest = (start: number, end: number, more: object = {}) => ({
  id: 'c1',
  slug: 'cup',
  title: 'Winter Cup',
  startsAt: inSeconds(start),
  endsAt: inSeconds(end),
  freezeAt: null,
  status: 'SCHEDULED',
  maxParticipants: 10,
  participants: 3,
  registered: false,
  serverTime: new Date().toISOString(),
  ...more,
});
const problems = [
  {
    label: 'A',
    challengeSlug: 'todo',
    title: 'Reject invalid items',
    stacks: ['java-spring-maven@1', 'node-express@1'],
    points: 100,
    openSessionId: null as string | null,
  },
];
const board = (more: object = {}) => ({
  state: 'LIVE',
  total: 2,
  page: 0,
  pageSize: 50,
  problems: [{ label: 'A', points: 100 }],
  rows: [
    { rank: 1, userId: '2', displayName: 'Ben', points: 100, penaltySeconds: 3725, problems: [{ label: 'A', points: 100, attempts: 3 }] },
    { rank: 2, userId: '1', displayName: 'Asha', points: 60, penaltySeconds: 60, problems: [{ label: 'A', points: 60, attempts: 1 }] },
  ],
  ...more,
});

function open(path: string, answers: Record<string, (init?: RequestInit) => Response>, roles: string[] = []) {
  const requests: string[] = [];
  vi.stubGlobal('fetch', async (url: string, init?: RequestInit) => {
    const key = `${init?.method ?? 'GET'} ${url}`;
    requests.push(`${key} ${init?.body ?? ''}`.trim());
    const known: Record<string, (init?: RequestInit) => Response> = {
      'GET /api/v1/me': () => json({ id: '1', displayName: 'Asha', email: null, roles }),
      ...answers,
    };
    return known[key]?.(init) ?? json({ detail: `unexpected ${key}`, code: 'X' }, 404);
  });
  render(
    <QueryClientProvider client={createQueryClient(false)}>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return requests;
}

test('register before the start; the problems are still secret', async () => {
  let registered = false;
  open('/contests/cup', {
    'GET /api/v1/contests/cup': () => json({ contest: contest(3000, 6600, { registered }), problems: null }),
    'POST /api/v1/contests/cup/registrations': () => {
      registered = true;
      return json({ contest: contest(3000, 6600, { registered }), problems: null });
    },
  });
  expect(await screen.findByRole('timer', { name: 'Time until the start' })).toHaveTextContent(/^(50:00|49:5\d)$/);
  expect(screen.queryByText('Problems')).toBeNull();
  await userEvent.click(screen.getByRole('button', { name: 'Register' }));
  expect(await screen.findByText('You are registered.')).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Cancel the contest' })).toBeNull();
});

test('at the start the problems appear without a reload', async () => {
  open('/contests/cup', {
    'GET /api/v1/contests/cup': () => {
      const now = contest(1, 3600, { registered: true, ...started });
      return json({ contest: now, problems: Date.now() >= Date.parse(now.startsAt) ? problems : null });
    },
  });
  expect(await screen.findByText('You are registered.')).toBeVisible();
  expect(await screen.findByText('A. Reject invalid items', {}, { timeout: 4000 })).toBeVisible();
});
const started = { startsAt: inSeconds(2) };

test('a problem opens a session that belongs to the contest', async () => {
  const requests = open('/contests/cup', {
    'GET /api/v1/contests/cup': () => json({ contest: contest(-60, 3600, { registered: true }), problems }),
    'GET /api/v1/contests/cup/leaderboard?page=0': () => json(board()),
    'GET /api/v1/contests/cup/leaderboard/me': () => json({ rank: 2, total: 2, rows: [] }),
    'POST /api/v1/sessions': () => json({ detail: 'The contest is over.', code: 'CONTEST_NOT_RUNNING' }, 409),
  });
  await userEvent.selectOptions(await screen.findByLabelText('Stack'), 'node-express@1');
  await userEvent.click(screen.getByRole('button', { name: 'Open' }));
  expect(requests.some((r) => r.startsWith('POST'))).toBe(false);
  await userEvent.click(await screen.findByRole('button', { name: 'I agree, open the problem' }));
  expect(await screen.findByText('The contest is over.')).toBeVisible();
  expect(requests).toContain(
    'POST /api/v1/sessions {"challengeSlug":"todo","stackProfile":"node-express@1","mode":"CONTEST","contestId":"c1","rulesAccepted":true}',
  );
  // The rules are the same for the next problem, so nobody has to agree again
  await userEvent.click(screen.getByRole('button', { name: 'Open' }));
  expect(screen.queryByRole('dialog')).toBeNull();
  await vi.waitFor(() => expect(requests.filter((r) => r.startsWith('POST'))).toHaveLength(2));
});

test('the ranking shows places, the own row and the freeze', async () => {
  open('/contests/cup', {
    'GET /api/v1/contests/cup': () => json({ contest: contest(-60, 3600, { registered: true }), problems }),
    'GET /api/v1/contests/cup/leaderboard?page=0': () => json(board({ state: 'FROZEN' })),
    'GET /api/v1/contests/cup/leaderboard/me': () => json({ rank: 2, total: 2, rows: [] }),
  });
  const table = await screen.findByRole('table');
  const [, first, second] = within(table).getAllByRole('row');
  expect(first).toHaveTextContent('1Ben1001:02:05100 (3)');
  expect(second).toHaveTextContent('2Asha (you)60');
  expect(await screen.findByText(/The ranking is frozen.*You are in place 2 of 2/)).toBeVisible();
});

test('without the ranking, the contest still works', async () => {
  open('/contests/cup', {
    'GET /api/v1/contests/cup': () => json({ contest: contest(-60, 3600, { registered: true }), problems }),
    'GET /api/v1/contests/cup/leaderboard?page=0': () => json({ code: 'SERVICE_UNAVAILABLE' }, 503),
  });
  expect(await screen.findByText('A. Reject invalid items')).toBeVisible();
  expect(await screen.findByText(/The ranking is not available right now/)).toBeVisible();
});

test('only administrators get the form, and it sends what they chose', async () => {
  const challenges = { items: [{ slug: 'todo', title: 'Todo' }, { slug: 'shop', title: 'Shop' }], nextCursor: null };
  const requests = open(
    '/admin/contests/new',
    {
      'GET /api/v1/challenges?limit=50': () => json(challenges),
      'POST /api/v1/admin/contests': () => json({ detail: 'There is already a contest.', code: 'CONTEST_EXISTS' }, 409),
    },
    ['ADMIN'],
  );
  await userEvent.type(await screen.findByLabelText('Title'), 'Winter Cup!');
  const create = screen.getByRole('button', { name: 'Create the contest' });
  expect(create).toBeDisabled();
  await userEvent.click(await screen.findByRole('checkbox', { name: 'Shop' }));
  await userEvent.click(create);
  expect(await screen.findByText('There is already a contest.')).toBeVisible();
  const sent = JSON.parse(requests.find((r) => r.startsWith('POST'))!.split('contests ')[1]!);
  expect(sent).toMatchObject({ slug: 'winter-cup', title: 'Winter Cup!', maxParticipants: null });
  expect(sent.problems).toEqual([{ challengeSlug: 'shop', points: 100 }]);
  expect(Date.parse(sent.endsAt) - Date.parse(sent.startsAt)).toBe(3_600_000);
  expect(Date.parse(sent.endsAt) - Date.parse(sent.freezeAt)).toBe(600_000);
});

test('the bell shows news when the server says so', async () => {
  let news = { items: [] as object[], unread: 0 };
  const requests = open('/contests', {
    'GET /api/v1/contests': () => json([contest(3000, 6600)]),
    'GET /api/v1/me/notifications?limit=20': () => json(news),
    'GET /api/v1/me/notification-preferences': () =>
      json({ emailEnabled: true, disabledTypes: [], email: 'asha@example.test' }),
    'PUT /api/v1/me/notification-preferences': () =>
      json({ emailEnabled: false, disabledTypes: [], email: 'asha@example.test' }),
    'POST /api/v1/me/notifications/n1:read': () => new Response(null, { status: 204 }),
    'GET /api/v1/contests/cup': () => json({ contest: contest(-7200, -3600), problems }),
  });
  expect(await screen.findByRole('link', { name: 'Winter Cup' })).toBeVisible();
  await vi.waitFor(() => expect(FakeEventSource.open).toHaveLength(1));
  news = {
    items: [
      {
        id: 'n1',
        type: 'CONTEST_RESULT',
        data: { contestSlug: 'cup', contestTitle: 'Winter Cup', rank: '2', participants: '30', points: '160' },
        createdAt: new Date().toISOString(),
        read: false,
      },
      { id: 'n2', type: 'FROM_THE_FUTURE', data: {}, createdAt: new Date().toISOString(), read: true },
    ],
    unread: 1,
  };
  act(() => void FakeEventSource.open[0]!.dispatchEvent(new Event('unread')));

  await userEvent.click(await screen.findByRole('button', { name: 'Notifications, 1 new' }));
  await userEvent.click(await screen.findByRole('checkbox', { name: 'Also by email to asha@example.test' }));
  await vi.waitFor(() =>
    expect(requests).toContain(
      'PUT /api/v1/me/notification-preferences {"emailEnabled":false,"disabledTypes":[]}',
    ),
  );
  await userEvent.click(screen.getByRole('button', { name: /you reached place 2 of 30 with 160 points/ }));
  expect(await screen.findByRole('heading', { name: 'Winter Cup' })).toBeVisible();
  expect(requests).toContain('POST /api/v1/me/notifications/n1:read');
});

test('times and names', () => {
  expect(remaining(3 * 86_400_000)).toBe('3 days');
  expect(remaining(90_000)).toBe('01:30');
  expect(toSlug('  Été & Winter Cup 2026! ')).toBe('t-winter-cup-2026');
  const times = { startsAt: '2026-01-01T10:00:00Z', endsAt: '2026-01-01T11:00:00Z' };
  const at = (iso: string) => Date.parse(iso);
  expect(phaseOf({ ...times, status: 'SCHEDULED' }, at('2026-01-01T10:00:00Z'))).toBe('RUNNING');
  expect(phaseOf({ ...times, status: 'FROZEN' }, at('2026-01-01T11:00:00Z'))).toBe('OVER');
  expect(phaseOf({ ...times, status: 'CANCELLED' }, 0)).toBe('CANCELLED');
});
