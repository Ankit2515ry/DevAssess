import { ApiError } from '../api/http';
import type { FileApi, LoadedFile } from './files';
import type { Op, Recorder } from './recorder';

export interface OpenFile {
  readonly path: string;
  readonly state: 'loading' | 'ready' | 'binary' | 'failed';
  readonly text: string;
  /** The text differs from the last version that we saved or loaded. */
  readonly dirty: boolean;
  readonly saving: boolean;
  readonly error: string | null;
  /** The file changed on disk while it had changes here. version null: it was deleted. */
  readonly conflict: { text: string; version: string | null } | null;
}

interface Internal {
  view: OpenFile;
  saved: string;
  version: string | null;
  timer?: ReturnType<typeof setTimeout>;
  save?: Promise<void>;
}

const SAVE_AFTER_MS = 800;

/**
 * The files that are open in the editor. It saves changes after a short pause, and notices when
 * somebody else changed a file, for example "git checkout" in the terminal (design 02 §14).
 * React components read it with useSyncExternalStore.
 */
export class Documents {
  private files = new Map<string, Internal>();
  private snapshot: OpenFile[] = [];
  private readonly listeners = new Set<() => void>();

  constructor(
    private readonly api: FileApi,
    private readonly onSaved: () => void = () => {},
    private readonly recorder?: Pick<Recorder, 'loaded' | 'edited' | 'pasted' | 'closed'>,
  ) {}

  subscribe = (listener: () => void) => {
    this.listeners.add(listener);
    return () => void this.listeners.delete(listener);
  };
  getSnapshot = () => this.snapshot;

  async open(path: string) {
    if (this.files.has(path) && this.files.get(path)!.view.state !== 'failed') {
      return;
    }
    const view: OpenFile = {
      path,
      state: 'loading',
      text: '',
      dirty: false,
      saving: false,
      error: null,
      conflict: null,
    };
    const file: Internal = { view, saved: '', version: null };
    this.files.set(path, file);
    this.changed();
    try {
      this.loaded(file, await this.api.read(path));
    } catch (error) {
      this.update(file, { state: 'failed', error: text(error) });
    }
  }

  /** @param ops the same change as a difference, for the recording */
  edit(path: string, newText: string, ops: Op[] = []) {
    const file = this.files.get(path);
    if (!file || file.view.state !== 'ready' || file.view.text === newText) {
      return;
    }
    this.update(file, { text: newText, dirty: newText !== file.saved });
    this.recorder?.edited(path, newText, ops);
    this.saveSoon(file);
  }

  /** The last change came from the clipboard. */
  pasted(path: string) {
    this.recorder?.pasted(path);
  }

  /** Saves now, for example when the editor loses the focus. */
  async flush(path: string): Promise<void> {
    const file = this.files.get(path);
    if (file) {
      clearTimeout(file.timer);
      await file.save;
      if (file.view.dirty && !file.view.conflict) {
        file.save = this.save(file).finally(() => (file.save = undefined));
        await file.save;
      }
    }
  }

  async flushAll() {
    await Promise.all([...this.files.keys()].map((path) => this.flush(path)));
  }

  hasUnsaved = () => [...this.files.values()].some((file) => file.view.dirty);

  /** Saves and closes. @returns false if it could not be saved, then it stays open */
  async close(path: string, force = false): Promise<boolean> {
    if (!force) {
      await this.flush(path);
      if (this.files.get(path)?.view.dirty) {
        return false;
      }
    }
    clearTimeout(this.files.get(path)?.timer);
    this.files.delete(path);
    this.recorder?.closed(path);
    this.changed();
    return true;
  }

  versionOf = (path: string) => this.files.get(path)?.version ?? null;

  /** Some files changed on disk. @param hashes their versions; a missing one means deleted */
  async changedOnDisk(paths: string[], hashes: Record<string, string>) {
    await Promise.all(
      paths.map(async (path) => {
        const file = this.files.get(path);
        if (!file || file.view.state === 'loading') {
          return;
        }
        await file.save; // our own save also causes such a message
        if (hashes[path] !== file.version || file.view.state === 'failed') {
          await this.compareWithDisk(file);
        }
      }),
    );
  }

  /** After a lost connection we may have missed messages. */
  recheck(tree: { path: string; sha256: string | null }[]) {
    const hashes = Object.fromEntries(tree.filter((e) => e.sha256).map((e) => [e.path, e.sha256!]));
    return this.changedOnDisk([...this.files.keys()], hashes);
  }

  /**
   * The workspace was moved to another computer, with files that can be 30 seconds old. What is
   * open here is newer, so we save it again instead of asking about every file.
   */
  async saveAgain(tree: { path: string; sha256: string | null }[]) {
    const hashes = new Map(tree.map((entry) => [entry.path, entry.sha256]));
    await Promise.all(
      [...this.files.values()].map(async (file) => {
        if (file.view.state !== 'ready') {
          return;
        }
        clearTimeout(file.timer);
        await file.save;
        const onDisk = hashes.get(file.view.path) ?? null;
        if (onDisk !== file.version || file.view.dirty) {
          file.version = onDisk;
          this.update(file, { dirty: true, conflict: null, error: null });
          await this.flush(file.view.path);
        }
      }),
    );
  }

  async keepMine(path: string) {
    const file = this.files.get(path);
    if (file?.view.conflict) {
      file.version = file.view.conflict.version;
      this.update(file, { conflict: null, dirty: true });
      await this.flush(path);
    }
  }

  takeDisk(path: string) {
    const file = this.files.get(path);
    const conflict = file?.view.conflict;
    if (file && conflict) {
      if (conflict.version === null) {
        void this.close(path, true);
      } else {
        this.loaded(file, conflict);
      }
    }
  }

  private loaded(file: Internal, content: { text: string | null; version: string | null }) {
    clearTimeout(file.timer);
    file.version = content.version;
    file.saved = content.text ?? '';
    this.update(file, {
      state: content.text === null ? 'binary' : 'ready',
      text: file.saved,
      dirty: false,
      error: null,
      conflict: null,
    });
    if (content.text !== null) {
      this.recorder?.loaded(file.view.path, content.text);
    }
  }

  private saveSoon(file: Internal) {
    clearTimeout(file.timer);
    if (file.view.dirty && !file.view.conflict) {
      file.timer = setTimeout(() => void this.flush(file.view.path), SAVE_AFTER_MS);
    }
  }

  private async save(file: Internal) {
    const sent = file.view.text;
    this.update(file, { saving: true });
    try {
      file.version = await this.api.write(file.view.path, sent, file.version);
      file.saved = sent;
      this.update(file, { saving: false, error: null, dirty: file.view.text !== sent });
      this.onSaved();
      this.saveSoon(file); // it may have changed while we were saving
    } catch (error) {
      this.update(file, { saving: false });
      if (error instanceof ApiError && ['FILE_CHANGED', 'VERSION_REQUIRED'].includes(error.code)) {
        await this.compareWithDisk(file);
      } else if (error instanceof ApiError && error.code === 'WORKSPACE_FROZEN') {
        // The files are being copied for a submission. That takes a moment, and this change comes after it.
        clearTimeout(file.timer);
        file.timer = setTimeout(() => void this.flush(file.view.path), 1000);
      } else {
        this.update(file, { error: text(error) });
        if (!(error instanceof ApiError) || error.status === 0 || error.status >= 500) {
          clearTimeout(file.timer);
          file.timer = setTimeout(() => void this.flush(file.view.path), 5000);
        }
      }
    }
  }

  private async compareWithDisk(file: Internal) {
    let disk: LoadedFile | null;
    try {
      disk = await this.api.read(file.view.path);
    } catch (error) {
      if (!(error instanceof ApiError) || error.code !== 'FILE_NOT_FOUND') {
        return; // the next save or message tries again
      }
      disk = null;
    }
    if (!file.view.dirty) {
      if (disk) {
        this.loaded(file, disk);
      } else {
        await this.close(file.view.path, true);
      }
    } else if (disk && disk.text === file.view.text) {
      this.loaded(file, disk);
    } else {
      clearTimeout(file.timer);
      this.update(file, { conflict: { text: disk?.text ?? '', version: disk?.version ?? null } });
    }
  }

  private update(file: Internal, change: Partial<OpenFile>) {
    file.view = { ...file.view, ...change };
    this.changed();
  }

  private changed() {
    this.snapshot = [...this.files.values()].map((file) => file.view);
    this.listeners.forEach((listener) => listener());
  }
}

const text = (error: unknown) => (error instanceof ApiError ? error.message : 'Something went wrong.');
