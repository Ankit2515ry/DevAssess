import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiError } from '../api/http';
import { ErrorBox } from '../components/ErrorBox';
import { Markdown } from '../components/Markdown';
import { RulesDialog } from '../components/RulesDialog';
import { fetchMySessions, isOpen, startSession, type SessionMode } from '../session/api';
import { fetchChallenge, fetchTicket, label, STACKS } from './api';

const MODES = { PRACTICE: 'Practice', TIMED: 'Timed', CONTEST: 'Contest' };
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
  const [rules, setRules] = useState(false);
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
  const open = sessions.data?.items.find((session) => session.challengeSlug === slug && session.mode !== 'CONTEST' && isOpen(session));
  const stack = chosen || challenge.data?.stacks[0]?.profile || '';
  const earlier = sessions.data?.items
    .filter((session) => session.challengeSlug === slug && session.status === 'COMPLETED')
    .slice(0, 5);
  // After a lost answer, the same click must not start a second session
  const keys = useRef(new Map<string, string>());
  const start = useMutation({
    mutationFn: (mode: SessionMode) => {
      const request = `${mode} ${stack}`;
      const key = keys.current.get(request) ?? crypto.randomUUID();
      keys.current.set(request, key);
      return startSession(slug, stack, mode, key);
    },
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
  const cannotStart = start.isPending || noFiles || ticket.isPending;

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
              disabled={cannotStart}
              onClick={() => start.mutate('PRACTICE')}
            >
              {start.isPending ? 'Starting…' : 'Start practice'}
            </button>
            <button type="button" disabled={cannotStart} onClick={() => setRules(true)}>
              Start timed
            </button>
          </>
        )}
      </div>
      {rules && (
        <RulesDialog
          title="Rules of a timed session"
          accept="I agree, start now"
          onCancel={() => setRules(false)}
          onAccept={() => {
            setRules(false);
            start.mutate('TIMED');
          }}
        >
          <li>
            You have {timeLimitMinutes} minutes. The time starts when your workspace is ready, and it cannot be stopped.
          </li>
          <li>You can submit once. When the time is over, your work is submitted automatically.</li>
        </RulesDialog>
      )}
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
      {earlier !== undefined && earlier.length > 0 && (
        <section>
          <h2>Your earlier sessions</h2>
          <ul>
            {earlier.map((session) => (
              <li key={session.id}>
                <Link to={`/sessions/${session.id}`}>
                  {MODES[session.mode]}, {new Date(session.createdAt).toLocaleString()}
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  );
}
