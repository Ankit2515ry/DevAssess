import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router';
import { ErrorBox } from '../components/ErrorBox';
import { Ide } from '../ide/Ide';
import { endSession, fetchSession, type Session } from './api';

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
  const session = useQuery({
    queryKey: ['session', id],
    queryFn: ({ signal }) => fetchSession(id, signal),
    staleTime: 0,
    refetchInterval: ({ state }) =>
      state.data?.status === 'PROVISIONING' ? 1000 : state.data?.status === 'ACTIVE' ? 30_000 : false,
  });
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
  if (session.data.status === 'ACTIVE') {
    return (
      <>
        {end.isError && (
          <p role="alert" className="error">
            {end.error.message}
          </p>
        )}
        <Ide session={session.data} ending={end.isPending} onEnd={() => end.mutate()} />
      </>
    );
  }
  return <NotActive session={session.data} />;
}

function NotActive({ session }: { session: Session }) {
  const back = <Link to={`/challenges/${session.challengeSlug}`}>Back to the challenge</Link>;
  if (session.status === 'PROVISIONING') {
    return (
      <div className="message-page">
        <h1>Preparing your workspace</h1>
        <p role="status">This takes a few seconds. If all workspaces are in use, it waits up to 2 minutes.</p>
      </div>
    );
  }
  return (
    <div className="message-page">
      <h1>{session.status === 'FAILED' ? 'The workspace could not be prepared' : 'This session is over'}</h1>
      {session.status === 'FAILED' && (
        <p role="alert">{REASONS[session.failureReason ?? ''] ?? `Please try again. (${session.failureReason})`}</p>
      )}
      <p>{back}</p>
    </div>
  );
}
