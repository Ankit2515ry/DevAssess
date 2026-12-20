import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { expect, test, vi } from 'vitest';
import { createQueryClient } from '../api/queryClient';
import { App } from '../App';

function open(roles: string[]) {
  const sent: string[] = [];
  const answers: Record<string, unknown> = {
    '/api/v1/me': { id: '1', displayName: 'Asha', email: null, roles },
    '/api/v1/me/notifications?limit=20': { items: [], unread: 0 },
    '/api/v1/admin/nodes': [
      { id: 'local', az: 'z', state: 'DOWN', capacityMb: 2048, reservedMb: 1536, usedMb: 1, lastHeartbeatAt: null },
    ],
    '/api/v1/admin/sandboxes': [
      {
        id: '0198-abcdef',
        sessionId: 's1',
        state: 'READY',
        stackProfile: 'node-express@1',
        nodeId: 'local',
        reservedMb: 1536,
        practice: true,
        createdAt: '2026-01-01T10:00:00Z',
        lastActivityAt: null,
        savedAt: null,
        failureReason: null,
      },
    ],
    '/api/v1/admin/warm-pools': [{ stackProfile: 'node-express@1', target: 0, ready: 0, starting: 0, reservedMb: 1536 }],
    '/api/v1/admin/grading-queue': {
      snapshotting: 0,
      queued: 3,
      running: 1,
      oldestSeconds: 42,
      gradedLastHour: 5,
      failedLastDay: 0,
    },
  };
  vi.stubGlobal('fetch', async (url: string, init?: RequestInit) => {
    if (init?.method) {
      sent.push(`${init.method} ${url} ${init.body ?? ''}`.trim());
      return new Response(null, { status: 204 });
    }
    return Response.json(answers[url] ?? {});
  });
  vi.stubGlobal('EventSource', class extends EventTarget {
    close() {}
  });
  render(
    <QueryClientProvider client={createQueryClient(false)}>
      <MemoryRouter initialEntries={['/admin']}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return sent;
}

test('an administrator sees the state and can change it', async () => {
  vi.spyOn(window, 'confirm').mockReturnValue(true);
  const sent = open(['ADMIN', 'CANDIDATE']);
  expect(await screen.findByText('DOWN')).toBeVisible();
  expect(await screen.findByText('42 s')).toBeVisible();
  expect(screen.getByRole('link', { name: 'Operations' })).toBeVisible();

  await userEvent.click(await screen.findByRole('button', { name: 'More node-express@1' }));
  await userEvent.click(screen.getByRole('button', { name: 'End' }));
  await vi.waitFor(() =>
    expect(sent).toEqual([
      'PUT /api/v1/admin/warm-pools/node-express%401 {"target":1}',
      'POST /api/v1/admin/sandboxes/0198-abcdef:kill',
    ]),
  );
});

test('others do not see the page', async () => {
  open(['CANDIDATE']);
  expect(await screen.findByText('Page not found')).toBeVisible();
  expect(screen.queryByRole('link', { name: 'Administration' })).toBeNull();
});
