import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { expect, test, vi } from 'vitest';
import { createQueryClient } from '../api/queryClient';
import { App } from '../App';

const saveAll = vi.fn(async () => {});
vi.mock('../ide/Ide', () => ({
  Ide: ({ session, onEnd, onSubmit, onReset, moving, workspace, countdown }: Parameters<typeof import('../ide/Ide').Ide>[0]) => (
    <>
      <input aria-label="unsaved text" />
      <span>{moving ? 'is moving' : `works in ${workspace.sandboxId}`}</span>
      <button type="button" onClick={onReset}>
        reset
      </button>
      <button type="button" onClick={onEnd}>
        the IDE
      </button>
      <button type="button" onClick={() => onSubmit(saveAll, session.mode === 'PRACTICE' ? 'MANUAL' : 'FINAL')}>
        submit
      </button>
      {countdown?.(saveAll)}
    </>
  ),
}));

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': status < 400 ? 'application/json' : 'application/problem+json' },
  });
const challenge = {
  slug: 'todo',
  title: 'Reject invalid items',
  difficulty: 'EASY',
  tags: [],
  version: 1,
  timeLimitMinutes: 60,
  aiPolicy: 'OFF',
  stacks: [{ profile: 'java@1', family: 'java-spring-maven', editable: ['src/**'], deny: [] }],
};
const session = (status: string, failureReason: string | null = null) => ({
  id: 's1',
  status,
  failureReason,
  challengeSlug: 'todo',
  stackProfile: 'java@1',
  mode: 'PRACTICE',
  createdAt: '2026-01-01T10:00:00Z',
  deadlineAt: null as string | null,
  timeCreditSeconds: 0,
  clockStopped: false,
  serverTime: '2026-01-01T10:00:00Z',
});

const workspace = (state: string, more: object = {}) => ({
  sandboxId: 'box-1',
  state,
  failureReason: null,
  savedAt: null,
  moving: false,
  movedAt: null,
  movedSavedAt: null,
  ...more,
});

function open(path: string, answers: Record<string, (init?: RequestInit) => Response>) {
  const requests: string[] = [];
  vi.stubGlobal('fetch', async (url: string, init?: RequestInit) => {
    const key = `${init?.method ?? 'GET'} ${url}`;
    requests.push(key);
    const known: Record<string, (init?: RequestInit) => Response> = {
      'GET /api/v1/me': () => json({ id: '1', displayName: 'Asha', email: null, roles: [] }),
      'GET /api/v1/challenges/todo': () => json(challenge),
      'GET /api/v1/challenges/todo/versions/1/ticket': () => new Response('# The task\n\n<script>bad()</script> *now*'),
      'GET /api/v1/me/sessions?limit=50': () => json({ items: [] }),
      'GET /api/v1/sessions/s1/workspace': () => json(workspace('READY')),
      ...answers,
    };
    return known[key]?.(init) ?? json({ detail: `unexpected ${key}` }, 500);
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

test('the challenge page shows the ticket, and "Start practice" leads to the IDE', async () => {
  let status = 'PROVISIONING';
  open('/challenges/todo', {
    'POST /api/v1/sessions': (init) => {
      expect(init?.body).toBe('{"challengeSlug":"todo","stackProfile":"java@1","mode":"PRACTICE"}');
      expect(new Headers(init?.headers).get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/);
      return json(session(status), 201);
    },
    'GET /api/v1/sessions/s1': () => json(session(status)),
  });
  expect(await screen.findByRole('heading', { name: 'The task' })).toBeVisible();
  expect(document.querySelector('script')).toBeNull();

  await userEvent.click(screen.getByRole('button', { name: 'Start practice' }));
  expect(await screen.findByText('Preparing your workspace')).toBeVisible();
  status = 'ACTIVE';
  expect(await screen.findByText('the IDE', {}, { timeout: 3000 })).toBeVisible();
});

test('an open session can be continued', async () => {
  open('/challenges/todo', { 'GET /api/v1/me/sessions?limit=50': () => json({ items: [session('ACTIVE')] }) });

  expect(await screen.findByRole('link', { name: 'Continue your session' })).toHaveAttribute('href', '/sessions/s1');
});

test('a challenge without files cannot be started', async () => {
  open('/challenges/todo', {
    'GET /api/v1/challenges/todo/versions/1/ticket': () => json({ code: 'TICKET_NOT_FOUND', detail: 'x' }, 404),
  });

  expect(await screen.findByText(/has no files yet/)).toBeVisible();
  expect(screen.getByRole('button', { name: 'Start practice' })).toBeDisabled();
});

test('a failed session explains why', async () => {
  open('/sessions/s1', { 'GET /api/v1/sessions/s1': () => json(session('FAILED', 'NO_CAPACITY')) });

  expect(await screen.findByRole('alert')).toHaveTextContent('All workspaces are in use');
  expect(screen.getByRole('link', { name: 'Back to the challenge' })).toBeVisible();
});

test('ending the session sends the CSRF token and leaves the IDE', async () => {
  document.cookie = 'XSRF-TOKEN=token-1';
  let status = 'ACTIVE';
  open('/sessions/s1', {
    'GET /api/v1/sessions/s1': () => json(session(status)),
    'GET /api/v1/sessions/s1/submissions': () => json({ items: [] }),
    'POST /api/v1/sessions/s1:end': (init) => {
      expect(new Headers(init?.headers).get('X-XSRF-TOKEN')).toBe('token-1');
      status = 'COMPLETED';
      return new Response(null, { status: 204 });
    },
  });
  await userEvent.click(await screen.findByText('the IDE'));

  expect(await screen.findByRole('heading', { name: 'This session is over' })).toBeVisible();
});

test('after an unclear answer, the next click submits with the same key', async () => {
  const keys: (string | null)[] = [];
  open('/sessions/s1', {
    'GET /api/v1/sessions/s1': () => json(session('ACTIVE')),
    'GET /api/v1/sessions/s1/submissions': () => json({ items: [] }),
    'POST /api/v1/sessions/s1/submissions': (init) => {
      expect(init?.body).toBe('{"kind":"MANUAL"}');
      keys.push(new Headers(init?.headers).get('Idempotency-Key'));
      return keys.length === 1
        ? json({ code: 'SUBMISSION_DELAYED', detail: 'Your files are not stored yet.' }, 503)
        : json({ id: 'x' }, 202);
    },
  });
  await userEvent.click(await screen.findByText('submit'));
  expect(await screen.findByRole('alert')).toHaveTextContent('Your files are not stored yet.');
  await userEvent.click(screen.getByText('submit'));
  await vi.waitFor(() => expect(screen.queryByRole('alert')).toBeNull());
  await userEvent.click(screen.getByText('submit'));
  await vi.waitFor(() => expect(keys).toHaveLength(3));

  expect(saveAll).toHaveBeenCalledTimes(3);
  expect(keys[1]).toBe(keys[0]);
  expect(keys[2]).not.toBe(keys[0]); // the second one was accepted, so this is new work
});

test('when the time is over, the files are saved and the editor makes room for the results', async () => {
  saveAll.mockClear();
  const timed = { ...session('ACTIVE'), mode: 'TIMED', deadlineAt: '2026-01-01T10:00:01Z' };
  open('/sessions/s1', {
    'GET /api/v1/sessions/s1': () => json(timed),
    'GET /api/v1/sessions/s1/submissions': () => json({ items: [] }),
  });
  expect(await screen.findByRole('timer')).toHaveTextContent('00:01');

  expect(await screen.findByRole('heading', { name: 'Your time is over' }, { timeout: 3000 })).toBeVisible();
  expect(screen.queryByText('the IDE')).toBeNull();
  expect(saveAll).toHaveBeenCalledTimes(1);
  expect(await screen.findByText('Waiting for your submission…')).toBeVisible();
});

test('a timed session starts only after the rules are accepted', async () => {
  const modes: string[] = [];
  open('/challenges/todo', {
    'POST /api/v1/sessions': (init) => {
      const body = JSON.parse(init!.body as string);
      modes.push(`${body.mode} ${body.rulesAccepted}`);
      return json(session('PROVISIONING'), 201);
    },
    'GET /api/v1/sessions/s1': () => json(session('PROVISIONING')),
  });
  await screen.findByRole('heading', { name: 'The task' });

  await userEvent.click(screen.getByRole('button', { name: 'Start timed' }));
  expect(await screen.findByRole('dialog', { name: 'Rules of a timed session' })).toHaveTextContent(
    /You have 60 minutes.*This session is recorded/,
  );
  await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));
  await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  expect(modes).toEqual([]);
  await userEvent.click(screen.getByRole('button', { name: 'Start timed' }));
  await userEvent.click(await screen.findByRole('button', { name: 'I agree, start now' }));
  expect(await screen.findByText('Preparing your workspace')).toBeVisible();
  expect(modes).toEqual(['TIMED true']);
});

test('a suspended workspace is resumed by itself', async () => {
  let state = workspace('SUSPENDED', { savedAt: '2026-01-01T10:00:00Z' });
  const requests = open('/sessions/s1', {
    'GET /api/v1/sessions/s1': () => json(session('ACTIVE')),
    'GET /api/v1/sessions/s1/workspace': () => json(state),
    'POST /api/v1/sessions/s1/workspace:resume': () => {
      state = workspace('CREATING', { sandboxId: 'box-2', savedAt: '2026-01-01T10:00:00Z' });
      return new Response(null, { status: 202 });
    },
  });
  expect(await screen.findByText(/Your saved work is being restored/)).toBeVisible();
  await vi.waitFor(() => expect(state.state).toBe('CREATING'));
  state = workspace('READY', { sandboxId: 'box-2' });
  expect(await screen.findByText('works in box-2', {}, { timeout: 3000 })).toBeVisible();
  expect(requests.filter((r) => r.includes(':resume'))).toHaveLength(1);
});

test('a workspace that cannot be restored offers a way out', async () => {
  vi.spyOn(window, 'confirm').mockReturnValue(true);
  let state = workspace('SUSPENDED', { failureReason: 'NO_CAPACITY' });
  const requests = open('/sessions/s1', {
    'GET /api/v1/sessions/s1': () => json(session('ACTIVE')),
    'GET /api/v1/sessions/s1/workspace': () => json(state),
    'POST /api/v1/sessions/s1/workspace:reset': () => {
      state = workspace('READY', { sandboxId: 'box-3' });
      return new Response(null, { status: 202 });
    },
  });
  expect(await screen.findByRole('alert')).toHaveTextContent('All workspaces are in use');
  expect(requests.some((r) => r.includes(':resume'))).toBe(false);
  await userEvent.click(screen.getByRole('button', { name: 'Start over with the starter files' }));
  expect(await screen.findByText('works in box-3')).toBeVisible();
});

test('the editor stays on the page while the workspace moves, but not after a reset', async () => {
  let state = workspace('READY');
  let now = session('ACTIVE');
  open('/sessions/s1', {
    'GET /api/v1/sessions/s1': () => json(now),
    'GET /api/v1/sessions/s1/workspace': () => json(state),
    'POST /api/v1/sessions/s1/workspace:reset': () => {
      state = workspace('READY', { sandboxId: 'box-9' });
      return new Response(null, { status: 202 });
    },
  });
  await userEvent.type(await screen.findByLabelText('unsaved text'), 'precious');
  state = workspace('CREATING', { sandboxId: 'box-2', moving: true });
  now = { ...now, clockStopped: true };
  expect(await screen.findByText('is moving', {}, { timeout: 12_000 })).toBeVisible();
  state = workspace('READY', { sandboxId: 'box-2', movedAt: '2026-01-01T10:05:00Z' });
  expect(await screen.findByText('works in box-2', {}, { timeout: 3000 })).toBeVisible();
  expect(screen.getByLabelText('unsaved text')).toHaveValue('precious');

  await userEvent.click(screen.getByRole('button', { name: 'reset' }));
  expect(await screen.findByText('works in box-9')).toBeVisible();
  expect(screen.getByLabelText('unsaved text')).toHaveValue('');
}, 20_000);

test('the clock stands still during a move, and a later deadline brings the editor back', async () => {
  const at = (seconds: number) => new Date(Date.parse('2026-01-01T10:00:00Z') + seconds * 1000).toISOString();
  let now = { ...session('ACTIVE'), mode: 'TIMED', deadlineAt: at(60) as string | null, clockStopped: true };
  open('/sessions/s1', { 'GET /api/v1/sessions/s1': () => json(now) });
  expect(await screen.findByText('Clock stopped')).toBeVisible();
  now = { ...now, clockStopped: false, deadlineAt: at(0) };
  expect(await screen.findByText('Your time is over', {}, { timeout: 5000 })).toBeVisible();
  now = { ...now, deadlineAt: at(90) };
  expect(await screen.findByRole('timer', {}, { timeout: 5000 })).toHaveTextContent('1:');
}, 15_000);
