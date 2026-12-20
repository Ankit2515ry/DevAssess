import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { Link, useParams } from 'react-router';
import { ErrorBox } from '../components/ErrorBox';
import { Ide } from '../ide/Ide';
import { Results } from '../results/Results';
import { useSubmit } from '../results/useSubmit';
import {
  endSession,
  fetchSession,
  fetchWorkspace,
  resetWorkspace,
  resumeWorkspace,
  type Session,
  type Workspace,
} from './api';
import { Countdown } from './Countdown';

const REASONS: Record<string, string> = {
  NO_CAPACITY: 'All workspaces are in use. End another session, or try again in a few minutes.',
  IMAGE_NOT_AVAILABLE: 'This challenge is not ready yet: its image is missing.',
  STARTER_NOT_FOUND: 'This challenge is not ready yet: its starter files are missing.',
  ENDED_BY_ADMIN: 'An administrator ended this workspace.',
  AUTOSAVE_DAMAGED: 'Your saved work cannot be read.',
  PROVISIONING_TIMEOUT: 'Preparing the workspace took too long. Please try again.',
};

export default function SessionPage() {
  const id = useParams().id!;
  return <OneSession key={id} id={id} />;
}

function OneSession({ id }: { id: string }) {
  const queryClient = useQueryClient();
  const [over, setOver] = useState<string | null>(null); // the deadline that has passed; it can still move
  const session = useQuery({
    queryKey: ['session', id],
    queryFn: ({ signal }) => fetchSession(id, signal),
    staleTime: 0,
    refetchInterval: ({ state }) => {
      switch (state.data?.status) {
        case 'PROVISIONING':
          return 1000;
        case 'SUBMITTING':
        case 'EXPIRING':
          return 2000;
        case 'ACTIVE':
          return state.data.clockStopped || over === state.data.deadlineAt ? 2000 : 30_000;
        default:
          return false;
      }
    },
  });
  const submit = useSubmit(session.data);
  const end = useMutation({
    mutationFn: () => endSession(id),
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: ['session', id] }),
        queryClient.invalidateQueries({ queryKey: ['my-sessions'] }),
      ]),
  });

  if (session.isPending) {
    return <p role="status">Loading the session…</p>;
  }
  if (!session.data) {
    return (
      <ErrorBox
        title="The session could not be loaded"
        error={session.error!}
        busy={session.isFetching}
        onRetry={() => session.refetch()}
      />
    );
  }
  const timeIsOver = over !== null && over === session.data.deadlineAt;
  // When the time is over, the editor disappears and saves for the last time while it does so.
  // The server waits some seconds longer, so these changes still count.
  if (session.data.status === 'ACTIVE' && !timeIsOver) {
    const error = submit.error ?? end.error;
    return (
      <>
        {error && (
          <p role="alert" className="error">
            {error.message}
          </p>
        )}
        <ActiveSession
          session={session.data}
          ending={end.isPending}
          onEnd={() => end.mutate()}
          submitting={submit.isPending}
          onSubmit={(saveAll, kind) => submit.mutate({ saveAll, kind })}
          countdown={
            session.data.deadlineAt
              ? (saveAll) =>
                  session.data.clockStopped ? (
                    <span className="timer">Clock stopped</span>
                  ) : (
                    <Countdown
                      key={session.data.deadlineAt}
                      session={session.data}
                      receivedAt={session.dataUpdatedAt}
                      onAlmostOver={() => void saveAll()}
                      onOver={() => setOver(session.data.deadlineAt)}
                    />
                  )
              : undefined
          }
        />
      </>
    );
  }
  return <NotActive session={session.data} timeIsOver={timeIsOver} />;
}

type IdeProps = Parameters<typeof Ide>[0];

/**
 * The session is active, but its workspace may be suspended or on its way to another computer. The
 * editor stays on the page during a move, because it has the newest text of the open files.
 */
function ActiveSession(props: Omit<IdeProps, 'workspace' | 'moving' | 'onReset'>) {
  const { session } = props;
  const { id } = session;
  const queryClient = useQueryClient();
  const key = ['workspace', id];
  const workspace = useQuery({
    queryKey: key,
    queryFn: ({ signal }) => fetchWorkspace(id, signal),
    staleTime: 0,
    refetchInterval: ({ state }) => (state.data?.state === 'READY' ? 10_000 : 1000),
  });
  const refresh = () => queryClient.invalidateQueries({ queryKey: key });
  const resume = useMutation({ mutationFn: () => resumeWorkspace(id), onSettled: refresh });
  const reset = useMutation({ mutationFn: () => resetWorkspace(id), onSettled: refresh });

  const now = workspace.data;
  const editor = useRef<{ key: string; sandboxId: string } | null>(null);
  if (now?.state === 'READY') {
    if (!editor.current || (editor.current.sandboxId !== now.sandboxId && !now.movedAt)) {
      editor.current = { key: now.sandboxId, sandboxId: now.sandboxId }; // other files: start with a new editor
    } else {
      editor.current.sandboxId = now.sandboxId;
    }
  }
  const starting = now?.state === 'CREATING' || now?.state === 'HYDRATING';
  const moving = starting && editor.current !== null && (now.moving || now.sandboxId === editor.current.sandboxId);
  if (now && now.state !== 'READY' && !moving) {
    editor.current = null;
  }

  const suspended = now?.state === 'SUSPENDED' && !now.failureReason ? now.sandboxId : null;
  const { mutate: startResume } = resume;
  useEffect(() => {
    if (suspended) {
      startResume(); // the page is open, so somebody wants to work
    }
  }, [suspended, startResume]);

  useEffect(() => {
    // The remaining time changes with a move. Its event takes a moment to arrive.
    const ask = () => void queryClient.invalidateQueries({ queryKey: ['session', id] });
    ask();
    const later = setTimeout(ask, 3000);
    return () => clearTimeout(later);
  }, [moving, queryClient, id]);

  if (now && editor.current) {
    return (
      <>
        {reset.error && (
          <p role="alert" className="error">
            {reset.error.message}
          </p>
        )}
        <Ide
          key={editor.current.key}
          {...props}
          workspace={now}
          moving={moving}
          onReset={() => reset.mutate()}
        />
      </>
    );
  }
  return (
    <NoEditor
      workspace={now}
      error={resume.error ?? reset.error ?? workspace.error}
      busy={resume.isPending || reset.isPending}
      onResume={() => resume.mutate()}
      onReset={() => {
        if (window.confirm('Go back to the starter files? ALL your changes in this session will be deleted.')) {
          reset.mutate();
        }
      }}
    />
  );
}

function NoEditor({
  workspace,
  error,
  busy,
  onResume,
  onReset,
}: {
  workspace?: Workspace;
  error: Error | null;
  busy: boolean;
  onResume: () => void;
  onReset: () => void;
}) {
  const problem = workspace?.state === 'SUSPENDED' ? workspace.failureReason : null;
  if (problem || error) {
    return (
      <div className="message-page">
        <h1>Your workspace could not be restored</h1>
        <p role="alert">{problem ? (REASONS[problem] ?? `Please try again. (${problem})`) : error!.message}</p>
        <p>
          <button type="button" className="primary" disabled={busy} onClick={onResume}>
            Try again
          </button>{' '}
          <button type="button" disabled={busy} onClick={onReset}>
            Start over with the starter files
          </button>
        </p>
      </div>
    );
  }
  return (
    <div className="message-page">
      <h1>Opening your workspace</h1>
      <p role="status">
        {workspace?.savedAt ? 'Your saved work is being restored.' : 'Your files are being prepared.'} This takes a few
        seconds.
      </p>
    </div>
  );
}

function NotActive({ session, timeIsOver }: { session: Session; timeIsOver: boolean }) {
  const back = session.contestSlug ? (
    <Link to={`/contests/${session.contestSlug}`}>Back to the contest</Link>
  ) : (
    <Link to={`/challenges/${session.challengeSlug}`}>Back to the challenge</Link>
  );
  if (session.status === 'PROVISIONING') {
    return (
      <div className="message-page">
        <h1>Preparing your workspace</h1>
        <p role="status">This takes a few seconds. If all workspaces are in use, it waits up to 2 minutes.</p>
      </div>
    );
  }
  if (session.status === 'FAILED') {
    return (
      <div className="message-page">
        <h1>The workspace could not be prepared</h1>
        <p role="alert">{REASONS[session.failureReason ?? ''] ?? `Please try again. (${session.failureReason})`}</p>
        <p>{back}</p>
      </div>
    );
  }
  const closing = ['ACTIVE', 'SUBMITTING', 'EXPIRING'].includes(session.status);
  return (
    <div className="message-page">
      <h1>
        {timeIsOver || session.status === 'EXPIRING'
          ? 'Your time is over'
          : closing
            ? 'Submitting your work'
            : 'This session is over'}
      </h1>
      {closing && (timeIsOver || session.status === 'EXPIRING') && <p>Your work is submitted automatically.</p>}
      <Results sessionId={session.id} expectMore={closing} />
      <p>{back}</p>
    </div>
  );
}
