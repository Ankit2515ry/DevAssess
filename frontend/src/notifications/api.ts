import { getJson, request } from '../api/http';

export interface Notification {
  id: string;
  type: string;
  data: Record<string, string>;
  createdAt: string;
  read: boolean;
}

export interface NotificationPage {
  items: Notification[];
  unread: number;
}

export interface Preferences {
  emailEnabled: boolean;
  disabledTypes: string[];
  email: string | null;
}

const base = '/api/v1/me/notifications';
export const STREAM_URL = `${base}/stream`;

export const fetchNotifications = (signal?: AbortSignal) => getJson<NotificationPage>(`${base}?limit=20`, signal);
export async function markRead(id: string) {
  await request(`${base}/${encodeURIComponent(id)}:read`, { method: 'POST' });
}
export async function markAllRead() {
  await request(`${base}:readAll`, { method: 'POST' });
}
export const fetchPreferences = (signal?: AbortSignal) =>
  getJson<Preferences>('/api/v1/me/notification-preferences', signal);
export async function savePreferences({ emailEnabled, disabledTypes }: Preferences) {
  const response = await request('/api/v1/me/notification-preferences', {
    method: 'PUT',
    body: JSON.stringify({ emailEnabled, disabledTypes }),
    headers: { 'Content-Type': 'application/json' },
  });
  return (await response.json()) as Preferences;
}

/** The text and the page behind it; null for types that this version of the page does not know. */
export function describe({ type, data }: Pick<Notification, 'type' | 'data'>): { text: string; to: string } | null {
  const contest = `/contests/${data.contestSlug}`;
  switch (type) {
    case 'RESULT_READY':
      return {
        text: `Your submission is graded: ${data.score} of ${data.maxScore} points.`,
        to: `/sessions/${data.sessionId}`,
      };
    case 'RESULT_CHANGED':
      return {
        text: `Your submission was graded again: ${data.score} instead of ${data.scoreBefore} of ${data.maxScore} points.`,
        to: `/sessions/${data.sessionId}`,
      };
    case 'CONTEST_RESULT_CHANGED':
      return {
        text:
          `${data.contestTitle}: submissions were graded again. You are now in place ${data.rank} of ` +
          `${data.participants} with ${data.points} points. Before, it was place ${data.rankBefore}.`,
        to: contest,
      };
    case 'CONTEST_STARTING':
      return { text: `${data.contestTitle} starts at ${clockTime(data.startsAt!)}.`, to: contest };
    case 'CONTEST_CANCELLED':
      return { text: `${data.contestTitle} is cancelled.`, to: contest };
    case 'CONTEST_RESULT':
      return {
        text: `${data.contestTitle}: you reached place ${data.rank} of ${data.participants} with ${data.points} points.`,
        to: contest,
      };
    default:
      return null;
  }
}

const clockTime = (iso: string) => new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
