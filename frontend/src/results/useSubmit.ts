import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useRef } from 'react';
import { ApiError } from '../api/http';
import type { Session } from '../session/api';
import { submissionsKey, submitWork, type Submission } from './api';

/** Submits the work. It lives outside the editor, because the editor disappears after a final submission. */
export function useSubmit(session: Pick<Session, 'id'> | undefined) {
  const queryClient = useQueryClient();
  // If no clear answer comes, the next click must not create a second submission. So it uses the same key.
  const key = useRef<{ kind: Submission['kind']; value: string } | null>(null);
  return useMutation({
    /** saveAll stores the open files first, or throws. FINAL ends the session. */
    mutationFn: async ({ saveAll, kind }: { saveAll: () => Promise<void>; kind: Submission['kind'] }) => {
      await saveAll();
      if (key.current?.kind !== kind) {
        key.current = { kind, value: crypto.randomUUID() };
      }
      try {
        const submission = await submitWork(session!.id, kind, key.current.value);
        key.current = null;
        return submission;
      } catch (error) {
        if (error instanceof ApiError && error.status >= 400 && error.status < 500) {
          key.current = null; // a clear "no"
        }
        throw error;
      }
    },
    retry: false,
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: submissionsKey(session!.id) }),
        queryClient.invalidateQueries({ queryKey: ['session', session!.id] }),
      ]),
  });
}
