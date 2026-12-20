import { ApiError, request } from '../api/http';

/** One change in a text: len characters at the position from became text. */
export interface Op {
  from: number;
  len: number;
  text: string;
}

export interface ActivityEvent {
  at: string;
  type: 'SNAPSHOT' | 'EDIT' | 'CLOSE' | 'HIDDEN' | 'VISIBLE' | 'GAP';
  path?: string;
  /** The whole file, for SNAPSHOT. null: it is too large to record. */
  text?: string | null;
  ops?: Op[];
  pasted?: boolean;
  data?: Record<string, string>;
}

export interface Batch {
  id: string;
  events: ActivityEvent[];
}

/** @param closing the page disappears, but the request must still arrive */
type Send = (batch: Batch, closing: boolean) => Promise<void>;

const SEND_EVERY_MS = 5000;
const MAX_EVENTS = 200; // the limit of the server
const MAX_CHARS = 200_000;
const MAX_FILE = 150_000;
/** If the server is away for long, the recording gets a gap instead of filling the memory. */
const MAX_WAITING = 5000;
const MAX_WAITING_CHARS = 3_000_000;
const ONE_MOMENT_MS = 2000;
const AFTER_STOP_MS = 60_000;

/**
 * Records the work in the editor for a review: the text of each file when it is opened, then every
 * change. The server can play this like a film. Only for sessions with session.recorded, where the
 * person agreed to it. It never disturbs the work: if it cannot send, the editor goes on.
 */
export class Recorder {
  private waiting: ActivityEvent[] = [];
  private batch: Batch | null = null;
  private sending = false;
  private over = false;
  /** What a reviewer would see now. undefined: not open. null: too large. */
  private readonly texts = new Map<string, string | null>();
  private timer?: ReturnType<typeof setInterval>;
  private stopTimer?: ReturnType<typeof setTimeout>;

  /**
   * @param now the time of the server. The clock of this computer can be wrong. It must not jump,
   *            because the server sorts the events by their times.
   */
  constructor(
    private readonly send: Send,
    private readonly now: () => number = Date.now,
  ) {}

  start() {
    clearInterval(this.timer);
    clearTimeout(this.stopTimer);
    this.timer = setInterval(() => void this.flush(), SEND_EVERY_MS);
    this.visible(document.visibilityState === 'visible');
  }

  /** The editor is closed. What is left is sent in the next minute. */
  stop() {
    this.visible(false);
    void this.flush();
    this.stopTimer = setTimeout(() => clearInterval(this.timer), AFTER_STOP_MS);
  }

  /** The file came from the disk: it was opened, or something else changed it. */
  loaded(path: string, text: string) {
    if (this.texts.get(path) !== text || !this.texts.has(path)) {
      this.snapshot(path, text);
    }
  }

  edited(path: string, text: string, ops: Op[]) {
    const before = this.texts.get(path);
    if (before === undefined || before === null || before === text) {
      if (before === undefined) {
        this.snapshot(path, text);
      }
      return;
    }
    const size = ops.reduce((sum, op) => sum + op.text.length, 0);
    if (ops.length === 0 || ops.length > 1000 || size > MAX_FILE || apply(before, ops) !== text) {
      this.snapshot(path, text); // not possible to describe it, so store the result
      return;
    }
    this.texts.set(path, text);
    this.joinTyping();
    this.add({ type: 'EDIT', path, ops });
  }

  /** The last change of this file came from the clipboard. The editor says so right after it. */
  pasted(path: string) {
    const last = this.waiting.at(-1);
    if (last?.type === 'EDIT' && last.path === path) {
      last.pasted = true;
    }
  }

  closed(path: string) {
    if (this.texts.delete(path)) {
      this.add({ type: 'CLOSE', path });
    }
  }

  visible(visible: boolean) {
    this.add({ type: visible ? 'VISIBLE' : 'HIDDEN' });
  }

  /** @param closing the browser closes the page: do not wait for the answer of another request */
  async flush(closing = false): Promise<void> {
    if (this.over || (this.sending && !closing)) {
      return;
    }
    this.joinTyping();
    if (this.sending) {
      const events = this.take();
      if (events.length > 0) {
        await this.send({ id: crypto.randomUUID(), events }, true).catch(() => this.gap());
      }
      return;
    }
    this.sending = true;
    try {
      while ((this.batch ??= this.next()) !== null) {
        await this.send(this.batch, closing);
        this.batch = null;
      }
    } catch (error) {
      this.failed(error);
    } finally {
      this.sending = false;
    }
  }

  private failed(error: unknown) {
    const status = error instanceof ApiError ? error.status : 0;
    if (status === 410) {
      this.over = true; // the session is over
      this.waiting = [];
      this.batch = null;
      clearInterval(this.timer);
    } else if (status === 400 || status === 413) {
      this.gap(); // it would fail again and again
    } else if (
      this.waiting.length > MAX_WAITING ||
      this.waiting.reduce((sum, event) => sum + size(event), 0) > MAX_WAITING_CHARS
    ) {
      this.gap();
    }
    // Everything else stays here, and the next call tries the same batch again
  }

  /** Forgets what could not be sent, says so, and begins again with the whole files. */
  private gap() {
    const lost = [...(this.batch?.events ?? []), ...this.waiting];
    const first = lost[0];
    const before = first?.type === 'GAP' ? Number(first.data?.seconds ?? 0) * 1000 : 0;
    const since = first ? Date.parse(first.at) - before : this.now();
    this.batch = null;
    this.waiting = [];
    this.add({ type: 'GAP', data: { seconds: String(Math.round((this.now() - since) / 1000)) } });
    this.texts.forEach((text, path) => this.add({ type: 'SNAPSHOT', path, text }));
  }

  private snapshot(path: string, text: string) {
    const kept = text.length > MAX_FILE ? null : text;
    this.texts.set(path, kept);
    this.add({ type: 'SNAPSHOT', path, text: kept });
  }

  private add(event: Omit<ActivityEvent, 'at'>) {
    if (!this.over) {
      this.waiting.push({ at: new Date(this.now()).toISOString(), ...event });
    }
  }

  private next() {
    const events = this.take();
    return events.length === 0 ? null : { id: crypto.randomUUID(), events };
  }

  private take() {
    let count = 0;
    let chars = 0;
    while (count < this.waiting.length && count < MAX_EVENTS) {
      chars += size(this.waiting[count]!);
      if (count > 0 && chars > MAX_CHARS) {
        break;
      }
      count++;
    }
    return this.waiting.splice(0, count);
  }

  /** "h", "e", "l", "l", "o" becomes one change "hello". Called before the next change arrives. */
  private joinTyping() {
    const [first, second] = this.waiting.slice(-2);
    if (!first || !second || !isTyping(first) || !isTyping(second) || first.path !== second.path) {
      return;
    }
    const one = first.ops![0]!;
    const two = second.ops![0]!;
    if (Date.parse(second.at) - Date.parse(first.at) > ONE_MOMENT_MS) {
      return;
    }
    const end = one.from + one.text.length;
    if (two.len === 0 && two.from === end) {
      one.text += two.text;
    } else if (two.text === '' && two.from + two.len === end && two.len <= one.text.length) {
      one.text = one.text.slice(0, -two.len);
    } else {
      return;
    }
    this.waiting.pop();
  }
}

const isTyping = ({ type, ops, pasted }: ActivityEvent) =>
  type === 'EDIT' && !pasted && ops!.length === 1 && ops![0]!.text.length <= 50;

const size = (event: ActivityEvent) =>
  100 + (event.text?.length ?? 0) + (event.ops?.reduce((sum, op) => sum + 40 + op.text.length, 0) ?? 0);

/** All changes refer to the text before, so the last one in the text comes first. */
export function apply(text: string, ops: Op[]): string {
  return [...ops]
    .sort((a, b) => b.from - a.from)
    .reduce(
      (now, op) => (op.from + op.len <= now.length ? now.slice(0, op.from) + op.text + now.slice(op.from + op.len) : now),
      text,
    );
}

export const sendTo =
  (sessionId: string): Send =>
  async (batch, closing) => {
    const body = JSON.stringify(batch);
    await request(`/api/v1/sessions/${encodeURIComponent(sessionId)}/activity:batch`, {
      method: 'POST',
      body,
      headers: { 'Content-Type': 'application/json' },
      // "keepalive" lets the request finish after the page is gone. The browser allows 64 KB for it.
      keepalive: closing && body.length < 20_000,
    });
  };
