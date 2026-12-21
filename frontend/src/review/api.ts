import { getJson, request } from '../api/http';
import type { ActivityEvent } from '../ide/recorder';
import type { Submission } from '../results/api';
import type { SessionMode } from '../session/api';

export interface RecordedSession {
  session: {
    id: string;
    userId: string;
    mode: SessionMode;
    challengeSlug: string;
    stackProfile: string;
    contestSlug: string | null;
    createdAt: string;
    startedAt: string | null;
    endedAt: string | null;
  };
  userName: string | null;
}

export interface SessionResult {
  sessionId: string;
  submissions: number;
  score: number | null;
  maxScore: number | null;
  integrityReview: boolean;
}

/** What the editor reported, and what the server saw in the terminals. */
export type ReplayEvent = Omit<ActivityEvent, 'type'> & { type: ActivityEvent['type'] | 'TERMINAL' | 'TESTS' | 'AI_EXCHANGE' };

export interface Signal {
  type: 'LARGE_PASTE' | 'SUDDEN_TEXT' | 'CHANGED_OUTSIDE' | 'AWAY' | 'GAP';
  at: string;
  path: string | null;
  /** Characters, or seconds for AWAY and GAP. */
  amount: number;
}

export interface Overview {
  submission: Submission;
  graderRevision: number | null;
  integrityFlags: string[];
  similar: { submissionId: string; sessionId: string; userId: string; percent: number }[];
}

export interface RegradeItem {
  regradeId: string;
  submissionId: string;
  sessionId: string;
  status: string;
  fromRevision: number | null;
  toRevision: number | null;
  scoreBefore: number | null;
  scoreAfter: number | null;
  maxScore: number | null;
  reason: string;
  requestedAt: string;
}

export interface SubmissionReview {
  overview: Overview;
  resultAttempt: number | null;
  outcome: string | null;
  tests: {
    testId: string;
    displayName: string;
    visibility: string;
    category: string | null;
    status: string;
    durationMs: number;
    message: string | null;
  }[];
  buildLog: string | null;
  ignoredFiles: string[];
  attempts: {
    attempt: number;
    graderRevision: number;
    outcome: string | null;
    score: number | null;
    maxScore: number | null;
    startedAt: string;
    finishedAt: string | null;
  }[];
  regrades: RegradeItem[];
}

export interface CodeChange {
  path: string;
  change: 'NEW' | 'MODIFIED' | 'DELETED';
  before: string | null;
  after: string | null;
  binary: boolean;
}

export interface Regrade {
  id: string;
  slug: string | null;
  reason: string;
  requestedAt: string;
  total: number;
  done: number;
  failed: number;
  changed: number;
}

export interface GradedVersion {
  version: {
    challengeVersionId: string;
    slug: string | null;
    stackProfile: string;
    submissions: number;
    oldestRevision: number | null;
  };
  latestRevision: number | null;
  outdated: boolean;
}

export interface AuditEntry {
  id: string;
  at: string;
  service: string;
  actorId: string;
  actorName: string | null;
  action: string;
  target: string;
  reason: string | null;
  details: Record<string, string> | null;
}

const sessions = '/api/v1/review/sessions';
const ofSession = (id: string) => `${sessions}/${encodeURIComponent(id)}`;
const ofSubmission = (id: string) => `/api/v1/review/submissions/${encodeURIComponent(id)}`;

export const SESSIONS_PER_PAGE = 50;
export function fetchSessions(contest: string | null, before: string | null, signal?: AbortSignal) {
  const query = new URLSearchParams({ ...(contest && { contest }), ...(before && { before }) }).toString();
  return getJson<RecordedSession[]>(query ? `${sessions}?${query}` : sessions, signal);
}
export const fetchResults = async (ids: string[], signal?: AbortSignal) =>
  ids.length === 0 ? [] : getJson<SessionResult[]>(`/api/v1/review/results?session=${ids.join(',')}`, signal);
export const fetchSession = (id: string, signal?: AbortSignal) => getJson<RecordedSession>(ofSession(id), signal);
export async function fetchTimeline(id: string, signal?: AbortSignal) {
  const events: ReplayEvent[] = [];
  let cursor: string | null = null;
  do {
    const path: string = `${ofSession(id)}/timeline${cursor ? `?cursor=${cursor}` : ''}`;
    const page: { events: ReplayEvent[]; next: string | null } = await getJson(path, signal);
    events.push(...page.events);
    cursor = page.next;
  } while (cursor);
  return events;
}
export const fetchSignals = (id: string, signal?: AbortSignal) =>
  getJson<Signal[]>(`${ofSession(id)}/integrity`, signal);
export const fetchOverviews = (id: string, signal?: AbortSignal) =>
  getJson<Overview[]>(`${ofSession(id)}/submissions`, signal);
export const fetchReview = (id: string, signal?: AbortSignal) => getJson<SubmissionReview>(ofSubmission(id), signal);
export const fetchCode = (id: string, signal?: AbortSignal) =>
  getJson<CodeChange[]>(`${ofSubmission(id)}/changes`, signal);

export const fetchVersions = (signal?: AbortSignal) =>
  getJson<GradedVersion[]>('/api/v1/admin/graded-versions', signal);
export const fetchRegrades = (signal?: AbortSignal) => getJson<Regrade[]>('/api/v1/admin/regrades', signal);
export const gradeAgain = (submissionId: string, reason: string, key: string) =>
  post(`/api/v1/admin/submissions/${encodeURIComponent(submissionId)}:regrade`, { reason }, key);
export const gradeAllAgain = (challengeVersionId: string, reason: string, key: string) =>
  post('/api/v1/admin/regrades', { challengeVersionId, reason }, key);

export const fetchAudit = (before: string | null, signal?: AbortSignal) =>
  getJson<AuditEntry[]>(`/api/v1/admin/audit${before ? `?before=${before}` : ''}`, signal);

/** The answer has no content. */
async function post(path: string, body: unknown, key: string) {
  await request(path, {
    method: 'POST',
    body: JSON.stringify(body),
    headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key },
  });
}
