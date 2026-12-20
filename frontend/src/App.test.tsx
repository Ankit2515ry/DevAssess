import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { expect, test, vi } from 'vitest';
import { createQueryClient } from './api/queryClient';
import { App } from './App';

const challenge = (slug: string, title: string) => ({
  slug,
  title,
  difficulty: 'EASY',
  tags: ['rest'],
  stacks: ['java-spring-maven'],
  timeLimitMinutes: 60,
});
const json = (body: unknown, status = 200, type = 'application/json') =>
  new Response(JSON.stringify(body), { status, headers: { 'content-type': type } });

const signedIn = () => json({ id: '1', displayName: 'Asha', email: null, roles: ['CANDIDATE'] });
const unauthorized = () => json({ code: 'UNAUTHORIZED' }, 401, 'application/problem+json');

/** Replaces the network. The first function gets the query parameters of each catalog request. */
function answerWith(answer: (query: URLSearchParams) => Response, me: () => Response = signedIn) {
  const requests: string[] = [];
  vi.stubGlobal('fetch', async (path: string, init?: RequestInit) => {
    if (path === '/api/v1/me') {
      return me();
    }
    if (path.startsWith('/api/v1/me/notifications')) {
      return json({ code: 'SERVICE_UNAVAILABLE' }, 503, 'application/problem+json'); // it is optional
    }
    if (path === '/logout') {
      requests.push(`${init?.method} ${path} ${new Headers(init?.headers).get('X-XSRF-TOKEN')}`);
      return new Response(null, { status: 204 });
    }
    requests.push(path);
    return answer(new URL(path, 'http://test').searchParams);
  });
  return requests;
}

function open(path = '/') {
  render(
    <QueryClientProvider client={createQueryClient(false)}>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

test('"Load more" sends the cursor and adds the next page', async () => {
  answerWith((query) =>
    query.get('cursor') === 'abc'
      ? json({ items: [challenge('b', 'Second')], nextCursor: null })
      : json({ items: [challenge('a', 'First')], nextCursor: 'abc' }),
  );
  open();

  await userEvent.click(await screen.findByRole('button', { name: 'Load more' }));

  expect(await screen.findByText('Second')).toBeVisible();
  expect(screen.getByText('First')).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument();
});

test('filters and tags change the request, and a tag can be removed', async () => {
  const requests = answerWith(() => json({ items: [challenge('a', 'First')], nextCursor: null }));
  open();
  await screen.findByText('First');

  await userEvent.selectOptions(screen.getByLabelText('Stack'), 'python-django');
  await userEvent.selectOptions(screen.getByLabelText('Difficulty'), 'HARD');
  await userEvent.click(await screen.findByRole('button', { name: 'rest' }));
  await vi.waitFor(() => expect(requests.at(-1)).toContain('stack=python-django&difficulty=HARD&tag=rest'));

  await userEvent.click(screen.getByRole('button', { name: /remove tag filter/ }));
  expect(screen.queryByRole('button', { name: /remove tag filter/ })).not.toBeInTheDocument();
});

test('filters are read from the address', async () => {
  const requests = answerWith(() => json({ items: [], nextCursor: null }));
  open('/?difficulty=HARD');

  expect(await screen.findByText('No challenges match these filters.')).toBeVisible();
  expect(requests[0]).toContain('difficulty=HARD');
});

test('a problem from the API shows its text and trace id, and can be retried', async () => {
  let down = true;
  answerWith(() =>
    down
      ? json({ detail: 'The service is not available.', code: 'X', traceId: 'abc123' }, 503, 'application/problem+json')
      : json({ items: [challenge('a', 'First')], nextCursor: null }),
  );
  open();
  expect(await screen.findByRole('alert')).toHaveTextContent('The service is not available.');
  expect(screen.getByRole('alert')).toHaveTextContent('abc123');

  down = false;
  await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
  expect(await screen.findByText('First')).toBeVisible();
});

test('a failing "Load more" keeps the challenges already shown', async () => {
  answerWith((query) =>
    query.has('cursor')
      ? new Response('', { status: 500 })
      : json({ items: [challenge('a', 'First')], nextCursor: 'abc' }),
  );
  open();
  await userEvent.click(await screen.findByRole('button', { name: 'Load more' }));

  expect(await screen.findByRole('alert')).toHaveTextContent('could not reach the server');
  expect(screen.getByText('First')).toBeVisible();
});

test('an unknown address shows a page with a way back', async () => {
  answerWith(() => json({}));
  open('/nope');

  expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeVisible();
});

test('without a session, only the sign-in page is shown', async () => {
  const requests = answerWith(() => json({}), unauthorized);
  open('/?signin=failed');

  const link = await screen.findByRole('link', { name: 'Sign in with GitHub' });
  expect(link).toHaveAttribute('href', '/oauth2/authorization/rj');
  expect(screen.getByRole('alert')).toHaveTextContent('The sign-in did not work');
  expect(requests).toEqual([]);
});

test('signing out sends the CSRF token and returns to the sign-in page', async () => {
  document.cookie = 'XSRF-TOKEN=token-1';
  const requests = answerWith(() => json({ items: [challenge('a', 'First')], nextCursor: null }));
  open();
  expect(await screen.findByText('Asha')).toBeVisible();

  await userEvent.click(screen.getByRole('button', { name: 'Sign out' }));

  expect(await screen.findByRole('link', { name: 'Sign in with GitHub' })).toBeVisible();
  expect(requests).toContain('POST /logout token-1');
});

test('a session that ends while the page is open leads to the sign-in page', async () => {
  answerWith(unauthorized);
  open();

  expect(await screen.findByRole('link', { name: 'Sign in with GitHub' })).toBeVisible();
});
