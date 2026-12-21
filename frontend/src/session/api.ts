import { getJson, postJson, request } from '../api/http';

export type SessionStatus =
  | 'PROVISIONING'
  | 'ACTIVE'
  | 'SUBMITTING'
  | 'EXPIRING'
  | 'COMPLETED'
  | 'FAILED'
  | 'ABANDONED';

export type SessionMode = 'PRACTICE' | 'TIMED' | 'CONTEST';

export interface Session {
  id: string;
  mode: SessionMode;
  status: SessionStatus;
  failureReason: string | null;
  challengeSlug: string;
  stackProfile: string;
  createdAt: string;
  deadlineAt: string | null;
  /** Time that we gave back, because our computers failed. It is already part of deadlineAt. */
  timeCreditSeconds: number;
  /** The workspace is moved to another computer, and this time does not count. */
  clockStopped: boolean;
  contestSlug: string | null;
  /** The person agreed that the work is recorded for a review. Never in practice. */
  recorded: boolean;
  /** How much the tutor may help, as the challenge says. */
  aiPolicy: 'OFF' | 'CONCEPTS' | 'HINTS' | 'FULL';
  serverTime: string;
}

export interface StreamTicket {
  ticket: string;
  url: string;
}

export type WorkspaceState =
  | 'CREATING'
  | 'HYDRATING'
  | 'READY'
  | 'SUSPENDING'
  | 'SUSPENDED'
  | 'LOST'
  | 'DESTROYING'
  | 'DESTROYED'
  | 'FAILED';

export interface Workspace {
  sandboxId: string;
  state: WorkspaceState;
  failureReason: string | null;
  /** The newest autosave; null if nothing has changed yet. */
  savedAt: string | null;
  /** The computer of the workspace failed, and the work is being moved to another one. */
  moving: boolean;
  /** When that was done, with the work from movedSavedAt. */
  movedAt: string | null;
  movedSavedAt: string | null;
}

export interface FileChange {
  path: string;
  change: 'NEW' | 'MODIFIED' | 'DELETED';
}

const base = (id: string) => `/api/v1/sessions/${encodeURIComponent(id)}`;

export const isOpen = (session: Session) => !['COMPLETED', 'FAILED', 'ABANDONED'].includes(session.status);

export const fetchSession = (id: string, signal?: AbortSignal) => getJson<Session>(base(id), signal);
export const fetchMySessions = (signal?: AbortSignal) =>
  getJson<{ items: Session[] }>('/api/v1/me/sessions?limit=50', signal);
/**
 * Except for practice, the person must have accepted the rules before.
 *
 * @param contestId only for the mode CONTEST
 */
export const startSession = (
  challengeSlug: string,
  stackProfile: string,
  mode: SessionMode,
  key: string,
  contestId?: string,
) =>
  postJson<Session>(
    '/api/v1/sessions',
    { challengeSlug, stackProfile, mode, contestId, rulesAccepted: mode !== 'PRACTICE' || undefined },
    key,
  );
export const endSession = (id: string) => postJson<void>(`${base(id)}:end`);
export const fetchWorkspace = (id: string, signal?: AbortSignal) =>
  getJson<Workspace>(`${base(id)}/workspace`, signal);
export const resumeWorkspace = (id: string) => send(`${base(id)}/workspace:resume`);
export const resetWorkspace = (id: string) => send(`${base(id)}/workspace:reset`);
export const createPreview = (id: string, port: number) => postJson<{ url: string }>(`${base(id)}/previews`, { port });
export const fetchChanges = (id: string, signal?: AbortSignal) => getJson<FileChange[]>(`${base(id)}/changes`, signal);
/** A file as it was in the beginning. */
export async function fetchStarterFile(id: string, path: string) {
  const address = `${base(id)}/starter/${path.split('/').map(encodeURIComponent).join('/')}`;
  return (await request(address, { headers: { Accept: '*/*' } })).text();
}
/** For requests whose answer has no content. */
async function send(path: string) {
  await request(path, { method: 'POST' });
}

export const createStreamTicket = (id: string) => postJson<StreamTicket>(`${base(id)}/stream-tickets`);
export const runVisibleTests = (id: string) => postJson<{ runId: string }>(`${base(id)}/visible-tests:run`);
