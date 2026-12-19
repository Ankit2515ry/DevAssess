import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { expect, test, vi } from 'vitest';
import { createQueryClient } from '../api/queryClient';
import { App } from '../App';

vi.mock('../ide/Ide', () => ({
  Ide: ({ onEnd }: { onEnd: () => void }) => (
    <button type="button" onClick={onEnd}>
      the IDE
    </button>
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
      expect(init?.body).toBe('{"challengeSlug":"todo","stackProfile":"java@1"}');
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
    'POST /api/v1/sessions/s1:end': (init) => {
      expect(new Headers(init?.headers).get('X-XSRF-TOKEN')).toBe('token-1');
      status = 'COMPLETED';
      return new Response(null, { status: 204 });
    },
  });
  await userEvent.click(await screen.findByText('the IDE'));

  expect(await screen.findByRole('heading', { name: 'This session is over' })).toBeVisible();
});
