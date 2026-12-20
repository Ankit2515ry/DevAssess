import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiError } from '../api/http';
import { isAdmin, useUser } from '../auth/user';
import { STACKS } from '../catalog/api';
import { ErrorBox } from '../components/ErrorBox';
import { RulesDialog } from '../components/RulesDialog';
import { startSession } from '../session/api';
import { cancelContest, contestKey, fetchContest, register, type Contest, type ContestProblem } from './api';
import { people } from './ContestsPage';
import { Ranking } from './Ranking';
import { minutesBetween, phaseOf, remaining, useServerNow, when } from './time';

/** Who agreed to the rules of which contest, until the page is loaded again. */
const accepted = new Set<string>();

export function ContestPage() {
  const slug = useParams().slug!;
  const queryClient = useQueryClient();
  const user = useUser().data;
  const details = useQuery({
    queryKey: contestKey(slug),
    queryFn: ({ signal }) => fetchContest(slug, signal),
    staleTime: 0,
    refetchInterval: 15_000,
  });
  const contest = details.data?.contest;
  const now = useServerNow(contest?.serverTime, details.dataUpdatedAt);
  const phase = contest && phaseOf(contest, now);
  const { refetch } = details;
  const seen = useRef(phase);
  useEffect(() => {
    if (seen.current && seen.current !== phase) {
      void refetch(); // it has just started, so now there are problems
    }
    seen.current = phase;
  }, [phase, refetch]);
  const refresh = () => queryClient.invalidateQueries({ queryKey: contestKey(slug) });
  const join = useMutation({ mutationFn: () => register(slug), onSettled: refresh });
  const cancel = useMutation({ mutationFn: () => cancelContest(slug), onSettled: refresh });

  if (details.isPending) {
    return <p role="status">Loading the contest…</p>;
  }
  if (!details.data || !contest) {
    return (
      <ErrorBox
        title="The contest could not be loaded"
        error={details.error!}
        busy={details.isFetching}
        onRetry={() => details.refetch()}
      />
    );
  }
  const { problems } = details.data;
  const error = join.error ?? cancel.error;
  const admin = user != null && isAdmin(user);

  return (
    <>
      <p>
        <Link to="/contests">All contests</Link>
      </p>
      <h1>{contest.title}</h1>
      <p className="facts">
        {when(contest.startsAt)}, {minutesBetween(contest.startsAt, contest.endsAt)} minutes, {people(contest)}
      </p>
      {phase === 'CANCELLED' && <p role="status">This contest was cancelled.</p>}
      {phase === 'BEFORE' && (
        <div className="start">
          <span>
            Starts in <Clock ms={Date.parse(contest.startsAt) - now} label="Time until the start" />
          </span>
          {contest.registered ? (
            <strong>You are registered.</strong>
          ) : (
            <button type="button" className="primary" disabled={join.isPending} onClick={() => join.mutate()}>
              {join.isPending ? 'Registering…' : 'Register'}
            </button>
          )}
          {admin && (
            <button
              type="button"
              disabled={cancel.isPending}
              onClick={() => window.confirm(`Cancel "${contest.title}"?`) && cancel.mutate()}
            >
              Cancel the contest
            </button>
          )}
        </div>
      )}
      {phase === 'RUNNING' && (
        <div className="start">
          <span>
            Ends in <Clock ms={Date.parse(contest.endsAt) - now} label="Remaining time" />
          </span>
          {!contest.registered && <span>You can only watch: registration was open until the start.</span>}
          {admin && <Link to={`/admin/reviews?contest=${contest.slug}`}>Review the sessions</Link>}
        </div>
      )}
      {phase === 'OVER' && admin && (
        <p>
          <Link to={`/admin/reviews?contest=${contest.slug}`}>Review the sessions</Link>
        </p>
      )}
      {error && (
        <p role="alert" className="error">
          {error.message}
        </p>
      )}
      {phase === 'BEFORE' && <Rules contest={contest} />}
      {problems && phase !== 'CANCELLED' && (
        <section aria-label="Problems" className="contest-group">
          <h2>Problems</h2>
          <ul className="challenges">
            {problems.map((problem) => (
              <Problem
                key={problem.label}
                problem={problem}
                contest={contest}
                canWork={phase === 'RUNNING' && contest.registered}
                agreement={`${user?.id} ${contest.id}`}
              />
            ))}
          </ul>
        </section>
      )}
      {(phase === 'RUNNING' || phase === 'OVER') && <Ranking contest={contest} />}
    </>
  );
}

function Clock({ ms, label }: { ms: number; label: string }) {
  return (
    <strong role="timer" aria-label={label} className="contest-clock">
      {remaining(ms)}
    </strong>
  );
}

function Rules({ contest }: { contest: Contest }) {
  return (
    <section aria-label="Rules" className="contest-group">
      <h2>How it works</h2>
      <ul>
        <li>The problems appear here at the start. Register before it.</li>
        <li>You can submit as often as you want. For each problem, your best result counts.</li>
        <li>
          With equal points, the faster one wins. Each submission that brings no progress costs 5 extra minutes, but only
          if you reach more points later.
        </li>
        {contest.freezeAt && (
          <li>
            The ranking stands still for the last {minutesBetween(contest.freezeAt, contest.endsAt)} minutes. You still
            see your own results.
          </li>
        )}
        <li>
          Your work in the editor and in the terminals is recorded, so that a person can review it. You see the details
          before you open your first problem.
        </li>
        <li>At the end, the files in your open workspaces are submitted automatically.</li>
      </ul>
    </section>
  );
}

function Problem({
  problem,
  contest,
  canWork,
  agreement,
}: {
  problem: ContestProblem;
  contest: Contest;
  canWork: boolean;
  agreement: string;
}) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [stack, setStack] = useState(problem.stacks[0]!);
  const [rules, setRules] = useState(false);
  // After a lost answer, the same click must not start a second session
  const keys = useRef(new Map<string, string>());
  const start = useMutation({
    mutationFn: () => {
      const key = keys.current.get(stack) ?? crypto.randomUUID();
      keys.current.set(stack, key);
      return startSession(problem.challengeSlug, stack, 'CONTEST', key, contest.id);
    },
    onSuccess: (session) => navigate(`/sessions/${session.id}`),
    onError: (error) => {
      if (error instanceof ApiError && error.status >= 400 && error.status < 500) {
        keys.current.delete(stack);
      }
      void queryClient.invalidateQueries({ queryKey: contestKey(contest.slug) });
    },
  });
  return (
    <li className="challenge">
      <div className="challenge-title">
        <h2>
          {problem.label}. {problem.title}
        </h2>
        <span className="difficulty">{problem.points} points</span>
      </div>
      {canWork && (
        <div className="start problem-start">
          {problem.openSessionId ? (
            <Link className="button primary" to={`/sessions/${problem.openSessionId}`}>
              Continue
            </Link>
          ) : (
            <>
              <label>
                Stack{' '}
                <select value={stack} onChange={(e) => setStack(e.target.value)}>
                  {problem.stacks.map((profile) => (
                    <option key={profile} value={profile}>
                      {STACKS[profile.split('@')[0]!] ?? profile}
                    </option>
                  ))}
                </select>
              </label>
              <button
                type="button"
                className="primary"
                disabled={start.isPending}
                onClick={() => (accepted.has(agreement) ? start.mutate() : setRules(true))}
              >
                {start.isPending ? 'Opening…' : 'Open'}
              </button>
            </>
          )}
        </div>
      )}
      {rules && (
        <RulesDialog
          title="Rules of the contest"
          accept="I agree, open the problem"
          onCancel={() => setRules(false)}
          onAccept={() => {
            accepted.add(agreement);
            setRules(false);
            start.mutate();
          }}
        >
          <li>You can submit as often as you want. For each problem, your best result counts.</li>
          <li>At the end of the contest, the files in your open workspaces are submitted automatically.</li>
        </RulesDialog>
      )}
      {start.isError && (
        <p role="alert" className="error">
          {start.error.message}
        </p>
      )}
    </li>
  );
}
