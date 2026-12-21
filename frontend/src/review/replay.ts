import { apply, type Op } from '../ide/recorder';
import type { ReplayEvent, Signal } from './api';

/** The open files at one moment. null: too large to be recorded. */
export type Files = ReadonlyMap<string, string | null>;

const CHECKPOINT_EVERY = 200;

/**
 * Plays a recording: the state after n events is the state after n - 1 events and one more change.
 * To go back, it begins at the last checkpoint and not at the start.
 */
export class Replay {
  private readonly checkpoints: Map<string, string | null>[] = [new Map()];
  private position = 0;
  private files = new Map<string, string | null>();
  private readonly times: number[];

  constructor(readonly events: ReplayEvent[]) {
    this.times = events.map((event) => Date.parse(event.at));
  }

  /** @param count how many events have happened */
  at(count: number): Files {
    const target = Math.max(0, Math.min(count, this.events.length));
    const checkpoint = Math.min(Math.floor(target / CHECKPOINT_EVERY), this.checkpoints.length - 1);
    if (target < this.position || checkpoint * CHECKPOINT_EVERY > this.position) {
      this.position = checkpoint * CHECKPOINT_EVERY;
      this.files = new Map(this.checkpoints[checkpoint]);
    }
    while (this.position < target) {
      play(this.files, this.events[this.position]!);
      this.position++;
      if (this.position % CHECKPOINT_EVERY === 0 && this.position / CHECKPOINT_EVERY === this.checkpoints.length) {
        this.checkpoints.push(new Map(this.files));
      }
    }
    return new Map(this.files);
  }

  /** How many events have happened at this time. Binary search. */
  countAt(time: number): number {
    let low = 0;
    let high = this.times.length;
    while (low < high) {
      const middle = (low + high) >> 1;
      if (this.times[middle]! <= time) {
        low = middle + 1;
      } else {
        high = middle;
      }
    }
    return low;
  }

  /** The file that somebody worked on last. */
  fileAt(count: number): string | null {
    for (let i = Math.min(count, this.events.length) - 1; i >= 0; i--) {
      const event = this.events[i]!;
      if (event.type === 'SNAPSHOT' || event.type === 'EDIT') {
        return event.path!;
      }
    }
    return null;
  }

  /** What the last event changed in this file, in the text after it. */
  changeAt(count: number, path: string | null): Op | null {
    const event = this.events[count - 1];
    return event?.type === 'EDIT' && event.path === path ? (event.ops?.at(-1) ?? null) : null;
  }
}

function play(files: Map<string, string | null>, event: ReplayEvent) {
  if (event.type === 'SNAPSHOT') {
    files.set(event.path!, event.text ?? null);
  } else if (event.type === 'CLOSE') {
    files.delete(event.path!);
  } else if (event.type === 'EDIT') {
    const before = files.get(event.path!);
    if (before !== undefined && before !== null) {
      files.set(event.path!, apply(before, event.ops ?? []));
    }
  }
}

const LONG_PASTE = 100;

/** The events that a person wants to read; null for normal typing, of which there are too many. */
export function describeEvent(event: ReplayEvent): string | null {
  switch (event.type) {
    case 'SNAPSHOT':
      return event.text == null ? `${event.path} is too large to be recorded` : `Opened or loaded again: ${event.path}`;
    case 'EDIT': {
      const length = event.ops?.reduce((sum, op) => sum + op.text.length, 0) ?? 0;
      return event.pasted && length >= LONG_PASTE ? `Pasted ${length} characters into ${event.path}` : null;
    }
    case 'CLOSE':
      return `Closed ${event.path}`;
    case 'HIDDEN':
      return 'Left the page';
    case 'VISIBLE':
      return 'Is on the page';
    case 'GAP':
      return `Recording is missing for ${duration(Number(event.data?.seconds ?? 0))}`;
    case 'TERMINAL':
      return `$ ${event.text}`;
    case 'AI_EXCHANGE':
      return `Asked the tutor: ${event.text}`;
    case 'TESTS':
      return event.data?.outcome === 'FINISHED'
        ? `Ran the visible tests: ${event.data.passed} passed, ${event.data.failed} failed`
        : 'Ran the visible tests without a result';
  }
}

export function describeSignal({ type, path, amount }: Signal): string {
  switch (type) {
    case 'LARGE_PASTE':
      return `${amount} characters pasted into ${path}`;
    case 'SUDDEN_TEXT':
      return `${amount} characters appeared at once in ${path}, not from the clipboard`;
    case 'CHANGED_OUTSIDE':
      return `${path} grew by ${amount} characters outside of the editor, for example in the terminal`;
    case 'AWAY':
      return `Away from the page for ${duration(amount)}`;
    case 'GAP':
      return `The recording has a gap of ${duration(amount)}`;
  }
}

export function duration(seconds: number) {
  const s = Math.max(0, Math.round(seconds));
  return s < 60 ? `${s} s` : s < 3600 ? `${Math.floor(s / 60)} min ${s % 60} s` : `${Math.floor(s / 3600)} h ${Math.floor((s % 3600) / 60)} min`;
}
