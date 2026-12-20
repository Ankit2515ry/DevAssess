import { getJson, postJson } from '../api/http';

export type SubmissionStatus = 'SNAPSHOTTING' | 'QUEUED' | 'RUNNING' | 'GRADED' | 'REJECTED' | 'FAILED';

export interface Submission {
  id: string;
  kind: 'MANUAL' | 'FINAL';
  source: 'USER' | 'AUTO_EXPIRY';
  status: SubmissionStatus;
  phase: string | null;
  failureReason: string | null;
  score: number | null;
  maxScore: number | null;
  submittedAt: string;
}

export interface GradedTest {
  name: string;
  hidden: boolean;
  category: string | null;
  status: 'PASSED' | 'FAILED' | 'SKIPPED' | 'MISSING';
  durationMs: number | null;
  message: string | null;
}

export interface SubmissionDetails {
  submission: Submission;
  outcome: string | null;
  categories: Record<string, { score: number; max: number }> | null;
  tests: GradedTest[];
  buildLog: string | null;
  ignoredFiles: string[];
  integrityWarning: boolean;
}

export const submissionsKey = (sessionId: string) => ['submissions', sessionId];
export const isFinished = (submission: Submission) =>
  ['GRADED', 'REJECTED', 'FAILED'].includes(submission.status);

const base = (id: string) => `/api/v1/submissions/${encodeURIComponent(id)}`;
const ofSession = (sessionId: string) => `/api/v1/sessions/${encodeURIComponent(sessionId)}/submissions`;

export const eventsUrl = (id: string) => `${base(id)}/events`;
export const fetchSubmission = (id: string, signal?: AbortSignal) => getJson<SubmissionDetails>(base(id), signal);
export const fetchSubmissions = async (sessionId: string, signal?: AbortSignal) =>
  (await getJson<{ items: Submission[] }>(ofSession(sessionId), signal)).items;
export const submitWork = (sessionId: string, kind: Submission['kind'], key: string) =>
  postJson<Submission>(ofSession(sessionId), { kind }, key);
