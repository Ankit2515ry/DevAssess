import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { ApiError } from '../api/http';
import { useUser } from '../auth/user';
import { clock } from '../session/Countdown';
import { fetchLeaderboard, fetchMyRank, type Contest, type Leaderboard } from './api';

const EVERY_MS = 10_000;

/**
 * Asks again every 10 seconds (design 02 §8.9). If nothing has changed, the server answers with an
 * empty 304, and the browser gives us the page it already has.
 */
export function Ranking({ contest }: { contest: Contest }) {
  const me = useUser().data?.id;
  const [page, setPage] = useState(0);
  const key = ['leaderboard', contest.slug];
  const board = useQuery({
    queryKey: [...key, page],
    queryFn: ({ signal }) => fetchLeaderboard(contest.slug, page, signal),
    staleTime: 0,
    refetchInterval: ({ state }) => (state.data?.state === 'FINAL' ? false : EVERY_MS),
  });
  const mine = useQuery({
    queryKey: [...key, 'me', board.data?.state],
    queryFn: ({ signal }) => fetchMyRank(contest.slug, signal),
    staleTime: 0,
    enabled: contest.registered && board.data !== undefined,
    refetchInterval: board.data?.state === 'FINAL' ? false : EVERY_MS,
  });

  return (
    <section aria-label="Ranking" className="contest-group">
      <h2>Ranking</h2>
      {board.isPending && <p role="status">Loading the ranking…</p>}
      {!board.data && board.isError && (
        <p role="alert">
          {board.error instanceof ApiError && board.error.code === 'CONTEST_NOT_FOUND'
            ? 'There is no ranking for this contest.'
            : 'The ranking is not available right now. Your submissions still count.'}
        </p>
      )}
      {board.data && (
        <>
          <p role="status" className={board.data.state === 'FROZEN' ? 'frozen' : 'facts'}>
            {stateText(board.data, contest)}
            {mine.data?.rank && ` You are in place ${mine.data.rank} of ${mine.data.total}.`}
          </p>
          {board.data.rows.length === 0 ? (
            <p>No results yet.</p>
          ) : (
            <Table board={board.data} me={me} />
          )}
          {board.data.total > board.data.pageSize && (
            <p className="pages">
              <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)}>
                Previous
              </button>{' '}
              Page {page + 1} of {Math.ceil(board.data.total / board.data.pageSize)}{' '}
              <button
                type="button"
                disabled={(page + 1) * board.data.pageSize >= board.data.total}
                onClick={() => setPage(page + 1)}
              >
                Next
              </button>
            </p>
          )}
        </>
      )}
    </section>
  );
}

function stateText(board: Leaderboard, contest: Contest) {
  switch (board.state) {
    case 'FINAL':
      return 'These are the final results.';
    case 'FROZEN':
      return 'The ranking is frozen. Newer submissions count, but you see them only after the end.';
    default:
      return Date.parse(contest.endsAt) <= Date.parse(contest.serverTime)
        ? 'The contest is over. We are waiting for the last results.'
        : 'Updated every 10 seconds.';
  }
}

function Table({ board, me }: { board: Leaderboard; me?: string }) {
  return (
    <div className="ranking">
      <table>
        <thead>
          <tr>
            <th className="number">Place</th>
            <th>Name</th>
            <th className="number">Points</th>
            <th className="number">Time</th>
            {board.problems.map((problem) => (
              <th key={problem.label} className="number" title={`${problem.points} points`}>
                {problem.label}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {board.rows.map((row) => (
            <tr key={row.userId} className={row.userId === me ? 'me' : undefined}>
              <td className="number">{row.rank}</td>
              <td className="name">
                {row.displayName}
                {row.userId === me && ' (you)'}
              </td>
              <td className="number">{row.points}</td>
              <td className="number">{clock(row.penaltySeconds * 1000)}</td>
              {board.problems.map(({ label }) => {
                const result = row.problems.find((problem) => problem.label === label);
                return (
                  <td key={label} className="number">
                    {result ? result.points : '–'}
                    {result && result.attempts > 1 && <small title="Submissions up to the best one"> ({result.attempts})</small>}
                  </td>
                );
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
