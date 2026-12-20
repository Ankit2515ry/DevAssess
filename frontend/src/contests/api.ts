import { getJson, postJson, request } from '../api/http';

export type ContestStatus = 'SCHEDULED' | 'RUNNING' | 'FROZEN' | 'ENDED' | 'FINALIZED' | 'CANCELLED';

export interface Contest {
  id: string;
  slug: string;
  title: string;
  startsAt: string;
  endsAt: string;
  /** From then on, the public ranking stands still; null = never. */
  freezeAt: string | null;
  status: ContestStatus;
  maxParticipants: number | null;
  participants: number;
  registered: boolean;
  serverTime: string;
}

export interface ContestProblem {
  label: string;
  challengeSlug: string;
  title: string;
  stacks: string[];
  points: number;
  openSessionId: string | null;
}

export interface ContestDetails {
  contest: Contest;
  /** null before the start */
  problems: ContestProblem[] | null;
}

export interface NewContest {
  slug: string;
  title: string;
  startsAt: string;
  endsAt: string;
  freezeAt: string | null;
  maxParticipants: number | null;
  problems: { challengeSlug: string; points: number }[];
}

export interface Row {
  rank: number;
  userId: string;
  displayName: string;
  points: number;
  penaltySeconds: number;
  problems: { label: string; points: number; attempts: number }[];
}

export interface Leaderboard {
  state: 'LIVE' | 'FROZEN' | 'FINAL';
  total: number;
  page: number;
  pageSize: number;
  problems: { label: string; points: number }[];
  rows: Row[];
}

export interface MyRank {
  rank: number | null;
  total: number;
  rows: Row[];
}

const base = (slug: string) => `/api/v1/contests/${encodeURIComponent(slug)}`;

/** The challenges that a contest can use, without paging. */
export const fetchChoices = (signal?: AbortSignal) =>
  getJson<{ items: { slug: string; title: string }[] }>('/api/v1/challenges?limit=50', signal);
export const contestKey = (slug: string) => ['contest', slug];
export const fetchContests = (signal?: AbortSignal) => getJson<Contest[]>('/api/v1/contests', signal);
export const fetchContest = (slug: string, signal?: AbortSignal) => getJson<ContestDetails>(base(slug), signal);
export const register = (slug: string) => postJson<ContestDetails>(`${base(slug)}/registrations`);
export const createContest = (contest: NewContest) => postJson<ContestDetails>('/api/v1/admin/contests', contest);
export async function cancelContest(slug: string) {
  await request(`/api/v1/admin/contests/${encodeURIComponent(slug)}:cancel`, { method: 'POST' });
}
export const fetchLeaderboard = (slug: string, page: number, signal?: AbortSignal) =>
  getJson<Leaderboard>(`${base(slug)}/leaderboard?page=${page}`, signal);
export const fetchMyRank = (slug: string, signal?: AbortSignal) =>
  getJson<MyRank>(`${base(slug)}/leaderboard/me`, signal);
