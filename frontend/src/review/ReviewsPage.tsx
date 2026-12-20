import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router';
import { ErrorBox } from '../components/ErrorBox';
import { AdminNav } from './AdminNav';
import { fetchResults, fetchSessions, SESSIONS_PER_PAGE, type RecordedSession } from './api';

/** The recorded sessions, newest first. */
export default function ReviewsPage() {
  const contest = useSearchParams()[0].get('contest');
  const pages = useInfiniteQuery({
    queryKey: ['review', 'sessions', contest],
    queryFn: ({ pageParam, signal }) => fetchSessions(contest, pageParam, signal),
    initialPageParam: null as string | null,
    getNextPageParam: (last) => (last.length < SESSIONS_PER_PAGE ? null : last.at(-1)!.session.id),
    staleTime: 0,
  });
  return (
    <div className="admin">
      <AdminNav />
      <h1>{contest ? `Reviews of the contest ${contest}` : 'Reviews'}</h1>
      <p>
        Timed sessions and sessions in contests are recorded.{' '}
        {contest && <Link to="/admin/reviews">Show all sessions</Link>}
      </p>
      {pages.isPending && <p role="status">Loading…</p>}
      {pages.isError && (
        <ErrorBox
          title="The recordings are not available. Is activity-service running?"
          error={pages.error}
          busy={pages.isFetching}
          onRetry={() => pages.refetch()}
        />
      )}
      {pages.data?.pages[0]?.length === 0 && <p>Nothing was recorded yet.</p>}
      {pages.data && pages.data.pages[0]!.length > 0 && (
        <section aria-label="Sessions">
          <table>
            <thead>
              <tr>
                <th>Person</th>
                <th>Challenge</th>
                <th>Kind</th>
                <th>Started</th>
                <th>Result</th>
                <th />
              </tr>
            </thead>
            {pages.data.pages.map((page) => (
              <Rows key={page[0]?.session.id ?? 'end'} sessions={page} />
            ))}
          </table>
          {pages.hasNextPage && (
            <button type="button" disabled={pages.isFetchingNextPage} onClick={() => pages.fetchNextPage()}>
              Show more
            </button>
          )}
        </section>
      )}
    </div>
  );
}

function Rows({ sessions }: { sessions: RecordedSession[] }) {
  const ids = sessions.map(({ session }) => session.id);
  // The results come from another service. The list works without them.
  const results = useQuery({
    queryKey: ['review', 'results', ids],
    queryFn: ({ signal }) => fetchResults(ids, signal),
    staleTime: 0,
  });
  return (
    <tbody>
      {sessions.map(({ session, userName }) => {
        const result = results.data?.find((r) => r.sessionId === session.id);
        return (
          <tr key={session.id}>
            <td>{userName ?? 'Unknown'}</td>
            <td>{session.challengeSlug}</td>
            <td>{session.contestSlug ? `Contest ${session.contestSlug}` : 'Timed'}</td>
            <td>{new Date(session.startedAt ?? session.createdAt).toLocaleString()}</td>
            <td>
              {result?.score != null ? `${points(result.score)} of ${points(result.maxScore)}` : session.endedAt ? '–' : 'in progress'}
              {result?.integrityReview && <strong className="bad"> look at it</strong>}
            </td>
            <td>
              <Link to={`/admin/reviews/${session.id}`} aria-label={`Review ${userName ?? 'Unknown'}, ${session.challengeSlug}`}>
                Review
              </Link>
            </td>
          </tr>
        );
      })}
    </tbody>
  );
}

export const points = (value: number | null) => (value === null ? '–' : String(Math.round(value * 10) / 10));
