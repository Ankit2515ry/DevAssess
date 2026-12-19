import { getJson, request } from '../api/http';

export const DIFFICULTIES = ['EASY', 'MEDIUM', 'HARD'] as const;

export const STACKS: Record<string, string> = {
  'java-spring-maven': 'Java Spring',
  'python-django': 'Python Django',
  'node-express': 'Node Express',
};

export interface Challenge {
  slug: string;
  title: string;
  difficulty: (typeof DIFFICULTIES)[number];
  tags: string[];
  stacks: string[];
  timeLimitMinutes: number;
}

export interface ChallengePage {
  items: Challenge[];
  nextCursor: string | null;
}

/** An empty text means "any". */
export interface CatalogFilter {
  stack: string;
  difficulty: string;
  tag: string;
}

const PAGE_SIZE = 3; // small, so that the few example challenges need more than one page

export function fetchChallenges(filter: CatalogFilter, cursor: string | null, signal?: AbortSignal) {
  const query = new URLSearchParams({ limit: String(PAGE_SIZE) });
  for (const [name, value] of Object.entries(filter)) {
    if (value) {
      query.set(name, value);
    }
  }
  if (cursor) {
    query.set('cursor', cursor);
  }
  return getJson<ChallengePage>(`/api/v1/challenges?${query}`, signal);
}

export interface ChallengeStack {
  profile: string;
  family: string;
  /** Patterns such as src/**. Only these files count for grading, except those in deny. */
  editable: string[];
  deny: string[];
}

export interface ChallengeDetails {
  slug: string;
  title: string;
  difficulty: (typeof DIFFICULTIES)[number];
  tags: string[];
  version: number;
  timeLimitMinutes: number;
  aiPolicy: 'OFF' | 'CONCEPTS' | 'HINTS' | 'FULL';
  stacks: ChallengeStack[];
}

export const fetchChallenge = (slug: string, signal?: AbortSignal) =>
  getJson<ChallengeDetails>(`/api/v1/challenges/${encodeURIComponent(slug)}`, signal);

export async function fetchTicket(slug: string, version: number, signal?: AbortSignal) {
  const path = `/api/v1/challenges/${encodeURIComponent(slug)}/versions/${version}/ticket`;
  return (await request(path, { signal, headers: { Accept: 'text/markdown, application/problem+json' } })).text();
}

/** EASY becomes Easy. */
export function label(value: string) {
  return value.charAt(0) + value.slice(1).toLowerCase();
}
