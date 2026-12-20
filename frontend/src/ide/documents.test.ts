import { beforeEach, expect, test, vi } from 'vitest';
import { ApiError } from '../api/http';
import { Documents } from './documents';
import type { FileApi } from './files';

/** A disk in memory. The version of a file is "v" and its text. */
class FakeDisk implements FileApi {
  files: Record<string, string> = {};
  writes: string[] = [];
  failure: Error | null = null;

  tree = async () => ({ entries: [], truncated: false });
  async read(path: string) {
    const text = this.files[path];
    if (text === undefined) {
      throw new ApiError(404, 'FILE_NOT_FOUND', 'There is no file at this path.');
    }
    return { text, version: `v${text}` };
  }
  async write(path: string, text: string, version: string | null) {
    if (this.failure) {
      throw this.failure;
    }
    const now = this.files[path];
    if ((now === undefined ? null : `v${now}`) !== version) {
      throw new ApiError(412, 'FILE_CHANGED', 'The file was changed after you opened it.');
    }
    this.writes.push(text);
    this.files[path] = text;
    return `v${text}`;
  }
  remove = async () => {};
  move = async () => {};
}

let disk: FakeDisk;
let documents: Documents;
const file = () => documents.getSnapshot()[0]!;

beforeEach(async () => {
  vi.useFakeTimers();
  disk = new FakeDisk();
  disk.files['a.txt'] = 'one';
  documents = new Documents(disk);
  await documents.open('a.txt');
  return () => void vi.useRealTimers();
});

test('saves once, after a short pause in typing', async () => {
  documents.edit('a.txt', 'one t');
  await vi.advanceTimersByTimeAsync(500);
  documents.edit('a.txt', 'one two');
  expect(file().dirty).toBe(true);
  await vi.advanceTimersByTimeAsync(700);
  expect(disk.writes).toEqual([]);
  await vi.advanceTimersByTimeAsync(200);

  expect(disk.writes).toEqual(['one two']);
  expect(file().dirty).toBe(false);
});

test('typing during a save is saved afterwards', async () => {
  documents.edit('a.txt', 'two');
  const saving = documents.flush('a.txt');
  documents.edit('a.txt', 'three');
  await saving;
  expect(file().text).toBe('three');
  await vi.advanceTimersByTimeAsync(1000);

  expect(disk.files['a.txt']).toBe('three');
  expect(file().dirty).toBe(false);
});

test('a change on disk is loaded if there are no changes here', async () => {
  disk.files['a.txt'] = 'from git';
  await documents.changedOnDisk(['a.txt'], { 'a.txt': 'vfrom git' });

  expect(file()).toMatchObject({ text: 'from git', dirty: false, conflict: null });
});

test('changes on both sides are never overwritten without a decision', async () => {
  documents.edit('a.txt', 'mine');
  disk.files['a.txt'] = 'theirs';
  await vi.advanceTimersByTimeAsync(1000);

  expect(file()).toMatchObject({ text: 'mine', conflict: { text: 'theirs' } });
  documents.edit('a.txt', 'mine 2');
  await vi.advanceTimersByTimeAsync(10_000);
  expect(disk.files['a.txt']).toBe('theirs');

  await documents.keepMine('a.txt');
  expect(disk.files['a.txt']).toBe('mine 2');
  expect(file()).toMatchObject({ dirty: false, conflict: null });
});

test('"take disk version" drops the changes here', async () => {
  documents.edit('a.txt', 'mine');
  disk.files['a.txt'] = 'theirs';
  await documents.changedOnDisk(['a.txt'], { 'a.txt': 'vtheirs' });
  documents.takeDisk('a.txt');

  expect(file()).toMatchObject({ text: 'theirs', dirty: false, conflict: null });
});

test('the message about our own save changes nothing', async () => {
  documents.edit('a.txt', 'two');
  const saving = documents.flush('a.txt');
  await documents.changedOnDisk(['a.txt'], { 'a.txt': 'vtwo' });
  await saving;

  expect(file()).toMatchObject({ text: 'two', conflict: null });
});

test('a deleted file closes, but not if it has changes', async () => {
  delete disk.files['a.txt'];
  documents.edit('a.txt', 'mine');
  await documents.changedOnDisk(['a.txt'], {});
  expect(file().conflict).toEqual({ text: '', version: null });
  await documents.keepMine('a.txt');
  expect(disk.files['a.txt']).toBe('mine');

  delete disk.files['a.txt'];
  await documents.changedOnDisk(['a.txt'], {});
  expect(documents.getSnapshot()).toEqual([]);
});

test('after a network problem it tries again, and closing does not lose the text', async () => {
  disk.failure = new ApiError(0, 'UNREACHABLE', 'We could not reach the server.');
  documents.edit('a.txt', 'two');
  expect(await documents.close('a.txt')).toBe(false);
  expect(file()).toMatchObject({ text: 'two', dirty: true, error: 'We could not reach the server.' });

  disk.failure = null;
  await vi.advanceTimersByTimeAsync(6000);
  expect(disk.files['a.txt']).toBe('two');
  expect(file().error).toBeNull();
});

test('while the files are copied for a submission, a change waits without an error', async () => {
  disk.failure = new ApiError(409, 'WORKSPACE_FROZEN', 'Try again in a moment.');
  documents.edit('a.txt', 'two');
  await documents.flush('a.txt');
  expect(file()).toMatchObject({ dirty: true, saving: false, error: null });

  disk.failure = null;
  await vi.advanceTimersByTimeAsync(1100);
  expect(disk.files['a.txt']).toBe('two');
});

test('after a move to another computer, the newer text of open files is saved again', async () => {
  documents.edit('a.txt', 'two');
  await vi.advanceTimersByTimeAsync(1000);
  disk.files['b.txt'] = 'same';
  await documents.open('b.txt');
  disk.failure = new ApiError(409, 'WORKSPACE_NOT_READY', 'The workspace is moving.');
  documents.edit('a.txt', 'three'); // typed while nothing could be saved
  await vi.advanceTimersByTimeAsync(1000);
  disk.failure = null;
  disk.writes = [];
  disk.files['a.txt'] = 'one'; // the backup is older than both

  await documents.saveAgain([
    { path: 'a.txt', sha256: 'vone' },
    { path: 'b.txt', sha256: 'vsame' },
  ]);
  expect(disk.writes).toEqual(['three']);
  expect(file()).toMatchObject({ text: 'three', dirty: false, conflict: null, error: null });

  delete disk.files['a.txt']; // it was created after the backup
  await documents.saveAgain([{ path: 'b.txt', sha256: 'vsame' }]);
  expect(disk.files['a.txt']).toBe('three');
});
