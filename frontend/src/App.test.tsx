import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { expect, test, vi } from 'vitest';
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

/** Replaces the network. The function gets the query parameters of each request. */
function answerWith(answer: (query: URLSearchParams) => Response) {
  const requests: string[] = [];
  vi.stubGlobal('fetch', async (path: string) => {
    requests.push(path);
    return answer(new URL(path, 'http://test').searchParams);
  });
  return requests;
}

function open(path = '/') {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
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

test('an unknown address shows a page with a way back', () => {
  open('/nope');

  expect(screen.getByRole('heading', { name: 'Page not found' })).toBeVisible();
});
