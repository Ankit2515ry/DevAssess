import { afterEach, beforeEach, expect, test, vi } from 'vitest';
import { ApiError } from '../api/http';
import { type ServerMessage, StreamClient } from './stream';

class FakeSocket {
  static readonly OPEN = 1;
  static all: FakeSocket[] = [];
  readyState = 1;
  sent: (string | Uint8Array)[] = [];
  onopen?: () => void;
  onmessage?: (event: { data: string | ArrayBuffer }) => void;
  onclose?: (event: { code: number }) => void;
  constructor(readonly url: string) {
    FakeSocket.all.push(this);
  }
  send(data: string | Uint8Array) {
    this.sent.push(data);
  }
  close() {
    this.readyState = 3;
  }
  receive(message: object) {
    this.onmessage?.({ data: JSON.stringify(message) });
  }
}

let tickets: number;
let problems: unknown[];
let client: StreamClient;
const socket = () => FakeSocket.all.at(-1)!;

beforeEach(async () => {
  vi.useFakeTimers();
  vi.stubGlobal('WebSocket', FakeSocket);
  FakeSocket.all = [];
  tickets = 0;
  problems = [];
  client = new StreamClient(
    async () => ({ ticket: `t${++tickets}`, url: 'ws://test' }),
    (error) => problems.push(error),
  );
  client.start();
  await vi.advanceTimersByTimeAsync(0);
  socket().onopen?.();
});
afterEach(() => {
  client.stop();
  vi.useRealTimers();
});

test('the ticket is the first message, and "ready" opens the stream', () => {
  expect(socket().sent).toEqual(['{"type":"auth","ticket":"t1"}']);
  expect(client.status).toBe('connecting');
  socket().receive({ type: 'ready' });
  expect(client.status).toBe('open');
});

test('terminal bytes go to the right terminal', () => {
  const seen: number[][] = [];
  client.onOutput(2, (bytes) => seen.push([...bytes]));
  socket().onmessage?.({ data: new Uint8Array([1, 0, 2, 65, 255]).buffer });
  socket().onmessage?.({ data: new Uint8Array([1, 0, 1, 66]).buffer });
  client.sendInput(2, new Uint8Array([67]));

  expect(seen).toEqual([[65, 255]]);
  expect(socket().sent.at(-1)).toEqual(new Uint8Array([1, 0, 2, 67]));
});

test('connects again with a new ticket, more slowly each time', async () => {
  socket().receive({ type: 'ready' });
  socket().onclose?.({ code: 1006 });
  expect(client.status).toBe('reconnecting');
  await vi.advanceTimersByTimeAsync(700);
  socket().onopen?.();
  expect(socket().sent).toEqual(['{"type":"auth","ticket":"t2"}']);

  socket().onclose?.({ code: 1006 });
  await vi.advanceTimersByTimeAsync(700);
  expect(tickets).toBe(2); // the second pause is at least 750 ms
  await vi.advanceTimersByTimeAsync(600);
  expect(tickets).toBe(3);
});

test('a silent connection counts as lost', async () => {
  socket().receive({ type: 'ready' });
  await vi.advanceTimersByTimeAsync(40_000);
  expect(socket().sent.at(-1)).toContain('"ping"');
  await vi.advanceTimersByTimeAsync(21_000);
  expect(tickets).toBe(2);
});

test('a sandbox that is gone and a refused ticket are reported', async () => {
  socket().onclose?.({ code: 4410 });
  expect(problems).toEqual([undefined]);

  const refused = new ApiError(409, 'WORKSPACE_NOT_READY', 'x');
  const other = new StreamClient(
    () => Promise.reject(refused),
    (error) => problems.push(error),
  );
  other.start();
  await vi.advanceTimersByTimeAsync(0);
  expect(problems.at(-1)).toBe(refused);
  other.stop();
});

test('nothing happens after stop', async () => {
  const messages: ServerMessage[] = [];
  client.onMessage((message) => messages.push(message));
  const old = socket();
  client.stop();
  old.receive({ type: 'ready' });
  old.onclose?.({ code: 1000 });
  await vi.advanceTimersByTimeAsync(60_000);

  expect(messages).toEqual([]);
  expect(tickets).toBe(1);
});

test('a tab that lost the session waits until the user wants it back', async () => {
  socket().receive({ type: 'ready' });
  socket().onclose?.({ code: 4409 });
  expect(client.status).toBe('taken');
  await vi.advanceTimersByTimeAsync(60_000);
  expect(FakeSocket.all).toHaveLength(1);

  client.takeBack();
  await vi.advanceTimersByTimeAsync(0);
  expect(FakeSocket.all).toHaveLength(2);
  socket().onopen?.();
  socket().receive({ type: 'ready' });
  expect(client.status).toBe('open');
});
