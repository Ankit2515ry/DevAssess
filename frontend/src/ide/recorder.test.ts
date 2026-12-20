import { beforeEach, expect, test, vi } from 'vitest';
import { ApiError } from '../api/http';
import { Documents } from './documents';
import type { FileApi } from './files';
import { apply, Recorder, type ActivityEvent, type Batch } from './recorder';

let sent: Batch[];
let failure: Error | null;
let recorder: Recorder;
const events = () => sent.flatMap((batch) => batch.events);
const short = ({ type, path, text, ops, pasted, data }: ActivityEvent) =>
  [type, path, text, ops?.map((op) => `${op.from},${op.len},${op.text}`).join(';'), pasted && 'pasted', data?.seconds]
    .filter((part) => part !== undefined && part !== false)
    .join(' ');

beforeEach(() => {
  vi.useFakeTimers({ now: Date.parse('2026-01-01T10:00:00Z') });
  sent = [];
  failure = null;
  recorder = new Recorder(async (batch) => {
    sent.push(structuredClone(batch));
    if (failure) {
      throw failure;
    }
  });
  return () => void vi.useRealTimers();
});

test('the first text, then typing as one change, and pastes apart from it', async () => {
  recorder.start();
  recorder.loaded('a.txt', 'one');
  recorder.loaded('a.txt', 'one'); // saved and seen again: nothing new
  type('one', 'a.txt', 3, ' two');
  recorder.edited('a.txt', 'one tw', [{ from: 6, len: 1, text: '' }]); // backspace
  recorder.edited('a.txt', 'one twPASTED', [{ from: 6, len: 0, text: 'PASTED' }]);
  recorder.pasted('a.txt');
  type('one twPASTED', 'a.txt', 12, 'x');
  recorder.closed('a.txt');
  await vi.advanceTimersByTimeAsync(5000);

  expect(events().map(short)).toEqual([
    'VISIBLE',
    'SNAPSHOT a.txt one',
    'EDIT a.txt 3,0, tw',
    'EDIT a.txt 6,0,PASTED pasted',
    'EDIT a.txt 12,0,x',
    'CLOSE a.txt',
  ]);
  expect(sent).toHaveLength(1);
});

test('a change that does not fit becomes a whole text', async () => {
  recorder.loaded('a.txt', 'one');
  recorder.edited('a.txt', 'something else', [{ from: 0, len: 0, text: 'x' }]);
  recorder.loaded('big.txt', 'x'.repeat(150_001));
  recorder.edited('big.txt', 'y', [{ from: 0, len: 150_001, text: 'y' }]);
  await recorder.flush();
  expect(events().map(short)).toEqual(['SNAPSHOT a.txt one', 'SNAPSHOT a.txt something else', 'SNAPSHOT big.txt ']);
  expect(events()[2]!.text).toBeNull();
});

test('a failed batch is sent again with the same id, and nothing is lost', async () => {
  failure = new ApiError(503, 'X', '');
  recorder.start();
  recorder.loaded('a.txt', 'one');
  await vi.advanceTimersByTimeAsync(5000);
  type('one', 'a.txt', 3, '!');
  failure = null;
  await vi.advanceTimersByTimeAsync(5000);

  expect(sent).toHaveLength(3);
  expect(sent[1]!.id).toBe(sent[0]!.id);
  expect(sent[1]!.events).toEqual(sent[0]!.events);
  expect(sent[2]!.events.map(short)).toEqual(['EDIT a.txt 3,0,!']);
});

test('when too much waits, the recording has a gap and begins again', async () => {
  failure = new ApiError(0, 'UNREACHABLE', '');
  recorder.loaded('a.txt', '');
  for (let i = 0; i < 5300; i++) {
    recorder.visible(i % 2 === 0);
  }
  recorder.edited('a.txt', 'new', [{ from: 0, len: 0, text: 'new' }]);
  await vi.advanceTimersByTimeAsync(90_000);
  await recorder.flush();
  sent = [];
  await vi.advanceTimersByTimeAsync(10_000);
  failure = null;
  await recorder.flush();
  expect(events().map(short)).toEqual(['GAP 90', 'SNAPSHOT a.txt new']);
});

test('it uses the clock of the server', async () => {
  const other = new Recorder(async (batch) => void sent.push(batch), () => Date.parse('2030-01-01T00:00:00Z'));
  other.visible(true);
  await other.flush();
  expect(events()[0]!.at).toBe('2030-01-01T00:00:00.000Z');
});

test('it stops when the session is over', async () => {
  failure = new ApiError(410, 'SESSION_OVER', '');
  recorder.start();
  await vi.advanceTimersByTimeAsync(60_000);
  expect(sent).toHaveLength(1);
});

test('large work goes in several requests, in order', async () => {
  for (let i = 0; i < 450; i++) {
    recorder.loaded(`${i}`, `${i}`);
  }
  await recorder.flush();
  expect(sent.map((batch) => batch.events.length)).toEqual([200, 200, 50]);
  expect(events().map((e) => e.path)).toEqual(Array.from({ length: 450 }, (_, i) => `${i}`));
});

test('several changes at once refer to the same text', () => {
  expect(apply('one two three', [{ from: 0, len: 3, text: '1' }, { from: 8, len: 5, text: '3' }])).toBe('1 two 3');
});

test('the open files report what happens to them', async () => {
  let disk = 'one';
  const api = {
    read: async () => ({ text: disk, version: disk }),
    write: async (_: string, text: string) => (disk = text),
  } as unknown as FileApi;
  const documents = new Documents(api, undefined, recorder);
  await documents.open('a.txt');
  documents.edit('a.txt', 'one!', [{ from: 3, len: 0, text: '!' }]);
  documents.pasted('a.txt');
  await documents.flush('a.txt');
  disk = 'from git';
  await documents.changedOnDisk(['a.txt'], { 'a.txt': 'from git' });
  await documents.close('a.txt');
  await recorder.flush();
  expect(events().map(short)).toEqual([
    'SNAPSHOT a.txt one',
    'EDIT a.txt 3,0,! pasted',
    'SNAPSHOT a.txt from git',
    'CLOSE a.txt',
  ]);
});

function type(before: string, path: string, at: number, text: string) {
  let now = before;
  [...text].forEach((char, i) => {
    now = now.slice(0, at + i) + char + now.slice(at + i);
    recorder.edited(path, now, [{ from: at + i, len: 0, text: char }]);
  });
}
