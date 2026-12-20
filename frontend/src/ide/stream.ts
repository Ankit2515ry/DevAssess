import type { StreamTicket } from '../session/api';

export interface TestCase {
  suite: string;
  name: string;
  status: 'PASSED' | 'FAILED' | 'SKIPPED';
  message: string | null;
  durationMs: number;
}

/** Messages from the server, see design 05 §10. */
export type ServerMessage =
  | { type: 'ready'; serverTime: string }
  | { type: 'term.exit'; termId: number; code: number }
  | { type: 'files.changed'; paths: string[]; hashes: Record<string, string> }
  | { type: 'test.output'; runId: string; chunk: string; replay?: boolean }
  | {
      type: 'test.result';
      runId: string;
      outcome: 'FINISHED' | 'TIMEOUT' | 'ERROR';
      passed: number;
      failed: number;
      tests: TestCase[];
    }
  | { type: 'sandbox.state'; state: string }
  | { type: 'error'; code: string; message: string }
  | { type: 'pong' };

/** taken: the session was opened in another tab, and that one has the connection now. */
export type StreamStatus = 'connecting' | 'open' | 'reconnecting' | 'taken';

const PING_MS = 20_000;
const SILENCE_MS = 45_000;
const MAX_INPUT = 16 * 1024;

/**
 * The one WebSocket of a session. When the connection breaks, it connects again by itself, first
 * after half a second, then more slowly. Every connection needs a new ticket.
 */
export class StreamClient {
  status: StreamStatus = 'connecting';
  private socket: WebSocket | null = null;
  private running = 0; // changes with every start and stop, so old callbacks know that they are old
  private failures = 0;
  private lastMessage = 0;
  private retry?: ReturnType<typeof setTimeout>;
  private pinger?: ReturnType<typeof setInterval>;
  private readonly statusListeners = new Set<() => void>();
  private readonly messageListeners = new Set<(message: ServerMessage) => void>();
  private readonly outputListeners = new Map<number, (bytes: Uint8Array) => void>();

  /** @param onProblem a ticket was refused or the sandbox is gone: the session may be over */
  constructor(
    private readonly createTicket: () => Promise<StreamTicket>,
    private readonly onProblem: (error?: unknown) => void,
  ) {}

  start() {
    const run = ++this.running;
    this.failures = 0;
    void this.connect(run);
    this.pinger = setInterval(() => {
      if (this.socket?.readyState === WebSocket.OPEN) {
        if (Date.now() - this.lastMessage > SILENCE_MS) {
          this.lost(run); // the network is gone, and nobody told us
        } else {
          this.send({ type: 'ping', ts: Date.now() });
        }
      }
    }, PING_MS);
  }

  /** The user wants to work in this tab again. */
  takeBack() {
    this.setStatus('connecting');
    this.start();
  }

  stop() {
    this.running++;
    clearTimeout(this.retry);
    clearInterval(this.pinger);
    this.socket?.close();
    this.socket = null;
  }

  send(message: object) {
    if (this.socket?.readyState === WebSocket.OPEN) {
      this.socket.send(JSON.stringify(message));
    }
  }

  /** Typed bytes: 1 byte channel, 2 bytes terminal number, then the input. */
  sendInput(termId: number, input: Uint8Array) {
    for (let from = 0; from < input.length; from += MAX_INPUT) {
      const part = input.subarray(from, from + MAX_INPUT);
      const frame = new Uint8Array(part.length + 3);
      frame.set([1, termId >> 8, termId & 0xff]);
      frame.set(part, 3);
      if (this.socket?.readyState === WebSocket.OPEN) {
        this.socket.send(frame);
      }
    }
  }

  onMessage = (listener: (message: ServerMessage) => void) => {
    this.messageListeners.add(listener);
    return () => void this.messageListeners.delete(listener);
  };

  onOutput(termId: number, listener: (bytes: Uint8Array) => void) {
    this.outputListeners.set(termId, listener);
    return () => void this.outputListeners.delete(termId);
  }

  onStatus = (listener: () => void) => {
    this.statusListeners.add(listener);
    return () => void this.statusListeners.delete(listener);
  };

  private setStatus(status: StreamStatus) {
    this.status = status;
    this.statusListeners.forEach((listener) => listener());
  }

  private async connect(run: number) {
    let ticket: StreamTicket;
    try {
      ticket = await this.createTicket();
    } catch (error) {
      if (run === this.running) {
        this.onProblem(error);
        this.lost(run);
      }
      return;
    }
    if (run !== this.running) {
      return;
    }
    const socket = new WebSocket(ticket.url);
    socket.binaryType = 'arraybuffer';
    this.socket = socket;
    socket.onopen = () => socket.send(JSON.stringify({ type: 'auth', ticket: ticket.ticket }));
    socket.onmessage = ({ data }) => {
      if (socket === this.socket) {
        this.lastMessage = Date.now();
        this.receive(data as string | ArrayBuffer);
      }
    };
    socket.onclose = ({ code }) => {
      if (socket === this.socket) {
        if (code === 4409) {
          this.stop(); // connecting again would take it away from the other tab
          this.setStatus('taken');
          return;
        }
        if (code === 4410) {
          this.onProblem();
        }
        this.lost(run);
      }
    };
  }

  private receive(data: string | ArrayBuffer) {
    if (typeof data !== 'string') {
      const frame = new Uint8Array(data);
      this.outputListeners.get((frame[1]! << 8) | frame[2]!)?.(frame.subarray(3));
      return;
    }
    const message = JSON.parse(data) as ServerMessage;
    if (message.type === 'ready') {
      this.failures = 0;
      this.setStatus('open');
    }
    this.messageListeners.forEach((listener) => listener(message));
  }

  private lost(run: number) {
    if (run !== this.running) {
      return;
    }
    const old = this.socket;
    this.socket = null;
    old?.close();
    this.setStatus('reconnecting');
    const pause = Math.min(8000, 500 * 2 ** this.failures++);
    clearTimeout(this.retry);
    // A random part, so that thousands of browsers do not all come back in the same moment
    this.retry = setTimeout(() => void this.connect(run), pause * (0.75 + Math.random() / 2));
  }
}
