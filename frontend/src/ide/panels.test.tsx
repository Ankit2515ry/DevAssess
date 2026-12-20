import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { expect, test, vi } from 'vitest';
import { createQueryClient } from '../api/queryClient';
import ChangesPanel from './ChangesPanel';
import { PreviewPanel } from './PreviewPanel';

vi.mock('./TextDiff', () => ({
  TextDiff: ({ original, modified }: { original: string; modified: string }) => (
    <p>
      {original} → {modified}
    </p>
  ),
}));

const show = (children: ReactNode) =>
  render(<QueryClientProvider client={createQueryClient(false)}>{children}</QueryClientProvider>);

const URL_1 = 'http://abc.preview.localhost:8091/';

test('the preview starts with the port of the stack and only when somebody looks', async () => {
  const ports: string[] = [];
  vi.stubGlobal('fetch', async (_url: string, init?: RequestInit) => {
    ports.push(String(init?.body));
    return new Response(JSON.stringify({ url: URL_1 }), { status: 201, headers: { 'content-type': 'application/json' } });
  });
  const panel = (visible: boolean) => (
    <QueryClientProvider client={createQueryClient(false)}>
      <PreviewPanel sessionId="s1" sandboxId="b1" stackProfile="python-django@1" visible={visible} />
    </QueryClientProvider>
  );
  const { rerender } = render(panel(false));
  expect(ports).toEqual([]);
  rerender(panel(true));
  const frame = await screen.findByTitle('Preview of your program');
  expect(ports).toEqual(['{"port":8000}']);
  expect(frame).toHaveAttribute('src', URL_1);
  expect(frame.getAttribute('sandbox')).not.toContain('allow-top-navigation');
  expect(screen.getByText('python manage.py migrate && python manage.py runserver')).toBeVisible();

  await userEvent.clear(screen.getByLabelText('Port'));
  await userEvent.type(screen.getByLabelText('Port'), '9000');
  await userEvent.click(screen.getByRole('button', { name: 'Show' }));
  await vi.waitFor(() => expect(ports).toEqual(['{"port":8000}', '{"port":9000}']));
});

test('the API tester sends JSON without cookies and shows the answer', async () => {
  const calls: { url: string; init?: RequestInit }[] = [];
  vi.stubGlobal('fetch', async (url: string | URL, init?: RequestInit) => {
    calls.push({ url: String(url), init });
    return String(url).startsWith('/api')
      ? new Response(JSON.stringify({ url: URL_1 }), { status: 201 })
      : new Response('{"id":7}', { status: 201, headers: { 'x-app': 'yes' } });
  });
  show(<PreviewPanel sessionId="s1" sandboxId="b1" stackProfile="node-express@1" visible />);
  await screen.findByTitle('Preview of your program');
  await userEvent.click(screen.getByRole('button', { name: 'API tester' }));
  await userEvent.selectOptions(screen.getByLabelText('Method'), 'POST');
  await userEvent.clear(screen.getByLabelText('Path'));
  await userEvent.type(screen.getByLabelText('Path'), '//evil.example/items?a=1');
  await userEvent.type(screen.getByLabelText('JSON body'), '{{"a":1}');
  await userEvent.type(screen.getByLabelText('Headers'), 'no header');
  await userEvent.click(screen.getByRole('button', { name: 'Send' }));
  expect(await screen.findByText(/Write one header per line/)).toBeVisible();
  await userEvent.clear(screen.getByLabelText('Headers'));
  await userEvent.type(screen.getByLabelText('Headers'), 'X-Customer: asha{enter}');
  await userEvent.click(screen.getByRole('button', { name: 'Send' }));

  expect(await screen.findByText('201')).toBeVisible();
  expect(screen.getByText(/"id": 7/)).toBeVisible();
  const { url, init } = calls.at(-1)!;
  expect(url).toBe(`${URL_1}evil.example/items?a=1`); // never another server
  expect(init).toMatchObject({ method: 'POST', body: '{"a":1}', credentials: 'omit' });
  expect(Object.fromEntries(init!.headers as Headers)).toEqual({ 'x-customer': 'asha', 'content-type': 'application/json' });
});

test('the changes show both versions of a file', async () => {
  const saved = vi.fn(async () => {});
  vi.stubGlobal('fetch', async (url: string) =>
    url.endsWith('/changes')
      ? Response.json([
          { path: 'a b.txt', change: 'MODIFIED' },
          { path: 'old.txt', change: 'DELETED' },
        ])
      : new Response(url.endsWith('/starter/a%20b.txt') ? 'before' : 'was here'),
  );
  const api = { read: async () => ({ text: 'after', version: 'v' }) } as never;
  show(<ChangesPanel sessionId="s1" api={api} saveAll={saved} />);

  expect(await screen.findByText('before → after')).toBeVisible();
  expect(saved).toHaveBeenCalled();
  await userEvent.click(screen.getByRole('button', { name: /old.txt/ }));
  expect(await screen.findByText(/was here →/)).toBeVisible();
});
