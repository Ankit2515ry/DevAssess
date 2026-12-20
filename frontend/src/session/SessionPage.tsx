import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { ErrorBox } from '../components/ErrorBox';
import { Ide } from '../ide/Ide';
import { Results } from '../results/Results';
import { useSubmit } from '../results/useSubmit';
import { endSession, fetchSession, type Session } from './api';
import { Countdown } from './Countdown';

const REASONS: Record<string, string> = {
  NO_CAPACITY: 'All workspaces are in use. End another session, or try again in a few minutes.',
  IMAGE_NOT_AVAILABLE: 'This challenge is not ready yet: its image is missing.',
  STARTER_NOT_FOUND: 'This challenge is not ready yet: its starter files are missing.',
  PROVISIONING_TIMEOUT: 'Preparing the workspace took too long. Please try again.',
};

export default function SessionPage() {
  const id = useParams().id!;
  return <OneSession key={id} id={id} />;
}

function OneSession({ id }: { id: string }) {
  const queryClient = useQueryClient();
  const [timeIsOver, setTimeIsOver] = useState(false);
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
          return timeIsOver ? 2000 : 30_000;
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
        <Ide
          session={session.data}
          ending={end.isPending}
          onEnd={() => end.mutate()}
          submitting={submit.isPending}
          onSubmit={(saveAll) => submit.mutate(saveAll)}
          countdown={
            session.data.deadlineAt
              ? (saveAll) => (
                  <Countdown
                    session={session.data}
                    receivedAt={session.dataUpdatedAt}
                    onAlmostOver={() => void saveAll()}
                    onOver={() => setTimeIsOver(true)}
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

function NotActive({ session, timeIsOver }: { session: Session; timeIsOver: boolean }) {
  const back = <Link to={`/challenges/${session.challengeSlug}`}>Back to the challenge</Link>;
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
