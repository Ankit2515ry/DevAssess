import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test, vi } from 'vitest';
import { createQueryClient } from '../api/queryClient';
import { readEvents, type ChatMessage, type TutorEvent } from './api';
import { TutorPanel } from './TutorPanel';

const bytes = new TextEncoder();
const event = (name: string, data: object) => `event:${name}\ndata:${JSON.stringify(data)}\n\n`;

test('events are read however the network cuts them', async () => {
  const all = bytes.encode(event('text', { text: 'Grüße\n\n`x`' }) + ':comment\n\n' + event('done', { failed: false, left: 2 }));
  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      all.forEach((byte) => controller.enqueue(Uint8Array.of(byte)));
      controller.close();
    },
  });
  const events: TutorEvent[] = [];
  for await (const found of readEvents(body)) {
    events.push(found);
  }
  expect(events).toEqual([
    { type: 'text', text: 'Grüße\n\n`x`' },
    { type: 'done', failed: false, left: 2 },
  ]);
});

/** A server that keeps the messages, and an answer that the test sends piece by piece. */
function open(left = 30, refuse?: { status: number; detail: string }) {
  const server = { left, messages: [] as Partial<ChatMessage>[], questions: [] as string[], aborted: false };
  let stream!: ReadableStreamDefaultController<Uint8Array>;
  vi.stubGlobal('fetch', async (_url: string, init?: RequestInit) => {
    if (init?.method !== 'POST') {
      return Response.json({ policy: 'HINTS', left: server.left, messages: server.messages });
    }
    server.questions.push(JSON.parse(init.body as string).text);
    if (refuse) {
      return new Response(JSON.stringify({ detail: refuse.detail }), {
        status: refuse.status,
        headers: { 'content-type': 'application/problem+json' },
      });
    }
    return new Response(
      new ReadableStream<Uint8Array>({
        start(controller) {
          stream = controller;
          init.signal!.addEventListener('abort', () => {
            server.aborted = true;
            controller.error(new DOMException('', 'AbortError'));
          });
        },
      }),
    );
  });
  const saveAll = vi.fn(async () => {});
  render(
    <QueryClientProvider client={createQueryClient(false)}>
      <TutorPanel sessionId="s1" saveAll={saveAll} />
    </QueryClientProvider>,
  );
  return { server, saveAll, push: (text: string) => stream.enqueue(bytes.encode(text)), close: () => stream.close() };
}

test('saves the files, then shows the answer while it arrives', async () => {
  const { server, saveAll, push, close } = open();
  await userEvent.type(await screen.findByLabelText('Your question'), 'Why?{Enter}');
  expect(await screen.findByText(/thinking/)).toBeVisible();
  await waitFor(() => expect(server.questions).toEqual(['Why?']));
  expect(saveAll).toHaveBeenCalled();

  push(event('reading', { path: 'src/A.java' }));
  expect(await screen.findByText('The tutor read src/A.java')).toBeVisible();
  push(event('text', { text: 'Look at **line' }));
  expect(await screen.findByText(/Look at/)).toBeVisible();
  push(event('text', { text: ' 3**. <b>no html</b>' }));
  expect((await screen.findByText('line 3')).tagName).toBe('STRONG');
  expect(screen.queryByText('no html', { selector: 'b' })).toBeNull();

  server.left = 29;
  server.messages = [{ role: 'USER', content: 'Why?' }, { role: 'ASSISTANT', content: 'Look at line 3.' }];
  push(event('done', { failed: false, left: 29 }));
  close();
  expect(await screen.findByText('29 questions left')).toBeVisible();
  expect(screen.getAllByText('Why?')).toHaveLength(1); // not twice: now and from the server
  expect(screen.queryByRole('alert')).toBeNull();
});

test('says it when there is no answer', async () => {
  const { push, close, server } = open();
  await userEvent.type(await screen.findByLabelText('Your question'), 'Why?{Enter}');
  await waitFor(() => expect(server.questions).toHaveLength(1));
  push(event('done', { failed: true, left: 30 }));
  close();
  expect(await screen.findByRole('alert')).toHaveTextContent('This question does not count');
});

test('a refused question stays in the box', async () => {
  open(30, { status: 429, detail: 'Please wait a minute before the next question.' });
  const box = await screen.findByLabelText('Your question');
  await userEvent.type(box, 'Why?{Enter}');
  expect(await screen.findByRole('alert')).toHaveTextContent('Please wait a minute');
  expect(box).toHaveValue('Why?');
});

test('stop ends the answer', async () => {
  const { server } = open();
  await userEvent.type(await screen.findByLabelText('Your question'), 'Why?{Enter}');
  await waitFor(() => expect(server.questions).toHaveLength(1));
  await userEvent.click(screen.getByRole('button', { name: 'Stop' }));
  await waitFor(() => expect(server.aborted).toBe(true));
  expect(await screen.findByRole('button', { name: 'Ask' })).toBeVisible();
  expect(screen.queryByRole('alert')).toBeNull();
});

test('without questions left, nothing can be asked', async () => {
  open(0);
  expect(await screen.findByLabelText('Your question')).toBeDisabled();
});
