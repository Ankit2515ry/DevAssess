import { getJson, request } from '../api/http';

export interface Node {
  id: string;
  az: string;
  state: 'ACTIVE' | 'FULL' | 'DRAINING' | 'DOWN';
  capacityMb: number;
  reservedMb: number;
  usedMb: number | null;
  lastHeartbeatAt: string | null;
}

export interface Sandbox {
  id: string;
  sessionId: string | null;
  state: string;
  stackProfile: string;
  nodeId: string | null;
  reservedMb: number;
  practice: boolean;
  createdAt: string;
  lastActivityAt: string | null;
  savedAt: string | null;
  failureReason: string | null;
}

export interface Pool {
  stackProfile: string;
  target: number;
  ready: number;
  starting: number;
  reservedMb: number;
}

export interface GradingQueue {
  snapshotting: number;
  queued: number;
  running: number;
  oldestSeconds: number | null;
  gradedLastHour: number;
  failedLastDay: number;
}

const base = '/api/v1/admin';
export const fetchNodes = (signal?: AbortSignal) => getJson<Node[]>(`${base}/nodes`, signal);
export const fetchSandboxes = (signal?: AbortSignal) => getJson<Sandbox[]>(`${base}/sandboxes`, signal);
export const fetchPools = (signal?: AbortSignal) => getJson<Pool[]>(`${base}/warm-pools`, signal);
export const fetchQueue = (signal?: AbortSignal) => getJson<GradingQueue>(`${base}/grading-queue`, signal);
export async function killSandbox(id: string) {
  await request(`${base}/sandboxes/${encodeURIComponent(id)}:kill`, { method: 'POST' });
}
export async function setWarmTarget(stackProfile: string, target: number) {
  await request(`${base}/warm-pools/${encodeURIComponent(stackProfile)}`, {
    method: 'PUT',
    body: JSON.stringify({ target }),
    headers: { 'Content-Type': 'application/json' },
  });
}
