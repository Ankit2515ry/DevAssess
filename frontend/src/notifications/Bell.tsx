import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import {
  describe,
  fetchNotifications,
  fetchPreferences,
  markAllRead,
  markRead,
  savePreferences,
  STREAM_URL,
  type Notification,
} from './api';

const KEY = ['notifications'];

/** News for this user. Without notification-service there is no bell, and everything else works. */
export function Bell() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const box = useRef<HTMLDivElement>(null);
  const news = useQuery({
    queryKey: KEY,
    queryFn: ({ signal }) => fetchNotifications(signal),
    retry: false,
    staleTime: 0,
    refetchInterval: 60_000,
  });
  const available = news.isSuccess;
  const visible = useVisible();
  const refresh = () => queryClient.invalidateQueries({ queryKey: KEY });
  const read = useMutation({ mutationFn: markRead, onSettled: refresh });
  const readAll = useMutation({ mutationFn: markAllRead, onSettled: refresh });

  useEffect(() => {
    // A browser opens at most 6 connections to one address. Hidden tabs must not use them up.
    if (!available || !visible) {
      return;
    }
    const events = new EventSource(STREAM_URL);
    events.addEventListener('unread', () => void queryClient.invalidateQueries({ queryKey: KEY }));
    return () => events.close();
  }, [available, visible, queryClient]);

  useEffect(() => {
    if (!open) {
      return;
    }
    const close = (event: Event) => {
      if (event instanceof KeyboardEvent ? event.key === 'Escape' : !box.current?.contains(event.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener('keydown', close);
    document.addEventListener('pointerdown', close);
    return () => {
      document.removeEventListener('keydown', close);
      document.removeEventListener('pointerdown', close);
    };
  }, [open]);

  if (!news.data) {
    return null;
  }
  const { unread } = news.data;
  const known = news.data.items.flatMap((item) => {
    const text = describe(item);
    return text ? [{ item, ...text }] : [];
  });

  function go(item: Notification, to: string) {
    if (!item.read) {
      read.mutate(item.id);
    }
    setOpen(false);
    void navigate(to);
  }

  return (
    <div className="bell" ref={box}>
      <button
        type="button"
        aria-expanded={open}
        aria-label={unread ? `Notifications, ${unread} new` : 'Notifications'}
        onClick={() => setOpen(!open)}
      >
        <svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true">
          <path
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinejoin="round"
            strokeLinecap="round"
            d="M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 21h4"
          />
        </svg>
        {unread > 0 && <span className="count">{unread > 99 ? '99+' : unread}</span>}
      </button>
      {open && (
        <div className="news" role="region" aria-label="Notifications">
          {known.length === 0 && <p>No notifications yet.</p>}
          <ul>
            {known.map(({ item, text, to }) => (
              <li key={item.id}>
                <button type="button" className={item.read ? undefined : 'new'} onClick={() => go(item, to)}>
                  {text}
                  <small>{new Date(item.createdAt).toLocaleString()}</small>
                </button>
              </li>
            ))}
          </ul>
          <div className="news-actions">
            {unread > 0 && (
              <button type="button" disabled={readAll.isPending} onClick={() => readAll.mutate()}>
                Mark all as read
              </button>
            )}
            <EmailSwitch />
          </div>
        </div>
      )}
    </div>
  );
}

function EmailSwitch() {
  const queryClient = useQueryClient();
  const key = ['notification-preferences'];
  const preferences = useQuery({ queryKey: key, queryFn: ({ signal }) => fetchPreferences(signal), staleTime: 0 });
  const save = useMutation({
    mutationFn: savePreferences,
    onSuccess: (saved) => queryClient.setQueryData(key, saved),
  });
  const now = preferences.data;
  if (!now) {
    return null;
  }
  if (!now.email) {
    return <small>No emails: we do not know a confirmed address. Sign in again to update it.</small>;
  }
  return (
    <label>
      <input
        type="checkbox"
        checked={save.isPending ? save.variables.emailEnabled : now.emailEnabled}
        disabled={save.isPending}
        onChange={(e) => save.mutate({ ...now, emailEnabled: e.target.checked })}
      />{' '}
      Also by email to {now.email}
      {save.isError && <small role="alert"> {save.error.message}</small>}
    </label>
  );
}

function useVisible() {
  const [visible, setVisible] = useState(() => document.visibilityState === 'visible');
  useEffect(() => {
    const look = () => setVisible(document.visibilityState === 'visible');
    document.addEventListener('visibilitychange', look);
    return () => document.removeEventListener('visibilitychange', look);
  }, []);
  return visible;
}
