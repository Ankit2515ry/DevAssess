import { getJson, postJson } from '../api/http';

export type SessionStatus =
  | 'PROVISIONING'
  | 'ACTIVE'
  | 'SUBMITTING'
  | 'EXPIRING'
  | 'COMPLETED'
  | 'FAILED'
  | 'ABANDONED';

export type SessionMode = 'PRACTICE' | 'TIMED';

export interface Session {
  id: string;
  mode: SessionMode;
  status: SessionStatus;
  failureReason: string | null;
  challengeSlug: string;
  stackProfile: string;
  createdAt: string;
  deadlineAt: string | null;
  serverTime: string;
}

export interface StreamTicket {
  ticket: string;
  url: string;
}

const base = (id: string) => `/api/v1/sessions/${encodeURIComponent(id)}`;

export const isOpen = (session: Session) => !['COMPLETED', 'FAILED', 'ABANDONED'].includes(session.status);

export const fetchSession = (id: string, signal?: AbortSignal) => getJson<Session>(base(id), signal);
export const fetchMySessions = (signal?: AbortSignal) =>
  getJson<{ items: Session[] }>('/api/v1/me/sessions?limit=50', signal);
export const startSession = (challengeSlug: string, stackProfile: string, mode: SessionMode, key: string) =>
  postJson<Session>('/api/v1/sessions', { challengeSlug, stackProfile, mode }, key);
export const endSession = (id: string) => postJson<void>(`${base(id)}:end`);
export const createStreamTicket = (id: string) => postJson<StreamTicket>(`${base(id)}/stream-tickets`);
export const runVisibleTests = (id: string) => postJson<{ runId: string }>(`${base(id)}/visible-tests:run`);
