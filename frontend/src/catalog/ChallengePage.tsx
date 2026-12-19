import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiError } from '../api/http';
import { ErrorBox } from '../components/ErrorBox';
import { Markdown } from '../components/Markdown';
import { fetchMySessions, isOpen, startSession } from '../session/api';
import { fetchChallenge, fetchTicket, label, STACKS } from './api';

const AI_POLICIES = {
  OFF: 'no AI assistant',
  CONCEPTS: 'the AI assistant explains concepts',
  HINTS: 'the AI assistant gives hints',
  FULL: 'the AI assistant may help with everything',
};

export function ChallengePage() {
  const slug = useParams().slug!;
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [chosen, setChosen] = useState('');
  const challenge = useQuery({
    queryKey: ['challenge', slug],
    queryFn: ({ signal }) => fetchChallenge(slug, signal),
  });
  const version = challenge.data?.version;
  const ticket = useQuery({
    queryKey: ['ticket', slug, version],
    queryFn: ({ signal }) => fetchTicket(slug, version!, signal),
    enabled: version !== undefined,
  });
  const sessions = useQuery({
    queryKey: ['my-sessions'],
    queryFn: ({ signal }) => fetchMySessions(signal),
    staleTime: 0,
  });
  const open = sessions.data?.items.find((session) => session.challengeSlug === slug && isOpen(session));
  const stack = chosen || challenge.data?.stacks[0]?.profile || '';
  const start = useMutation({
    mutationFn: () => startSession(slug, stack),
    onSuccess: (session) => navigate(`/sessions/${session.id}`),
    onError: () => queryClient.invalidateQueries({ queryKey: ['my-sessions'] }),
  });

  if (challenge.isPending) {
    return <p role="status">Loading the challenge…</p>;
  }
  if (challenge.isError) {
    return (
      <ErrorBox
        title="The challenge could not be loaded"
        error={challenge.error}
        busy={challenge.isFetching}
        onRetry={() => challenge.refetch()}
      />
    );
  }
  const { title, difficulty, timeLimitMinutes, aiPolicy, stacks } = challenge.data;
  const noFiles = ticket.error instanceof ApiError && ticket.error.code === 'TICKET_NOT_FOUND';

  return (
    <>
      <p>
        <Link to="/">All challenges</Link>
      </p>
      <h1>{title}</h1>
      <p className="facts">
        {label(difficulty)}, {timeLimitMinutes} minutes in timed mode, {AI_POLICIES[aiPolicy]}
      </p>
      <div className="start">
        {open ? (
          <Link className="button primary" to={`/sessions/${open.id}`}>
            Continue your session
          </Link>
        ) : (
          <>
            {stacks.length > 1 && (
              <label>
                Stack{' '}
                <select value={stack} onChange={(e) => setChosen(e.target.value)}>
                  {stacks.map((s) => (
                    <option key={s.profile} value={s.profile}>
                      {STACKS[s.family] ?? s.family}
                    </option>
                  ))}
                </select>
              </label>
            )}
            <button
              type="button"
              className="primary"
              disabled={start.isPending || noFiles || ticket.isPending}
              onClick={() => start.mutate()}
            >
              {start.isPending ? 'Starting…' : 'Start practice'}
            </button>
          </>
        )}
      </div>
      {start.isError && (
        <p role="alert" className="error">
          {start.error.message}
        </p>
      )}
      {noFiles && <p role="status">This example challenge has no files yet, so it cannot be started.</p>}
      {ticket.isError && !noFiles && (
        <ErrorBox
          title="The ticket could not be loaded"
          error={ticket.error}
          busy={ticket.isFetching}
          onRetry={() => ticket.refetch()}
        />
      )}
      {ticket.data && <Markdown text={ticket.data} />}
    </>
  );
}
