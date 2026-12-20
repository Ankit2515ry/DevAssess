import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { isAdmin, useUser } from '../auth/user';
import { ErrorBox } from '../components/ErrorBox';
import { fetchContests, type Contest } from './api';
import { minutesBetween, phaseOf, remaining, useServerNow, when, type Phase } from './time';

const TITLES: [string, Phase[]][] = [
  ['Running now', ['RUNNING']],
  ['Coming soon', ['BEFORE']],
  ['Past contests', ['OVER', 'CANCELLED']],
];

export function ContestsPage() {
  const user = useUser().data;
  const contests = useQuery({
    queryKey: ['contests'],
    queryFn: ({ signal }) => fetchContests(signal),
    staleTime: 0,
    refetchInterval: 30_000,
  });
  const now = useServerNow(contests.data?.[0]?.serverTime, contests.dataUpdatedAt);

  return (
    <>
      <h1>Contests</h1>
      {user && isAdmin(user) && (
        <p>
          <Link className="button" to="/admin/contests/new">
            New contest
          </Link>
        </p>
      )}
      {contests.isPending && <p role="status">Loading the contests…</p>}
      {contests.isError && !contests.data && (
        <ErrorBox
          title="The contests could not be loaded"
          error={contests.error}
          busy={contests.isFetching}
          onRetry={() => contests.refetch()}
        />
      )}
      {contests.data?.length === 0 && <p>There are no contests yet.</p>}
      {TITLES.map(([title, phases]) => {
        const found = (contests.data ?? []).filter((contest) => phases.includes(phaseOf(contest, now)));
        if (phases[0] === 'BEFORE') {
          found.reverse(); // the next one first
        }
        return (
          found.length > 0 && (
            <section key={title} aria-label={title} className="contest-group">
              <h2>{title}</h2>
              <ul className="challenges">
                {found.map((contest) => (
                  <ContestCard key={contest.id} contest={contest} now={now} />
                ))}
              </ul>
            </section>
          )
        );
      })}
    </>
  );
}

function ContestCard({ contest, now }: { contest: Contest; now: number }) {
  const phase = phaseOf(contest, now);
  return (
    <li className="challenge">
      <div className="challenge-title">
        <h2>
          <Link to={`/contests/${contest.slug}`}>{contest.title}</Link>
        </h2>
        {contest.registered && phase !== 'CANCELLED' && <span className="difficulty easy">Registered</span>}
      </div>
      <p>
        {when(contest.startsAt)}, {minutesBetween(contest.startsAt, contest.endsAt)} minutes, {people(contest)}
        {phase === 'BEFORE' && `, starts in ${remaining(Date.parse(contest.startsAt) - now)}`}
        {phase === 'RUNNING' && `, ends in ${remaining(Date.parse(contest.endsAt) - now)}`}
        {phase === 'CANCELLED' && ', cancelled'}
      </p>
    </li>
  );
}

export const people = ({ participants, maxParticipants }: Contest) =>
  maxParticipants === null
    ? `${participants} registered`
    : `${participants} of ${maxParticipants} places taken`;
