import { useInfiniteQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { ErrorBox } from '../components/ErrorBox';
import { AdminNav } from './AdminNav';
import { fetchAudit, type AuditEntry } from './api';

const PAGE = 50;
const ACTIONS: Record<string, string> = {
  RECORDING_VIEWED: 'looked at a recording',
  SUBMISSION_VIEWED: 'looked at a submission',
  CODE_VIEWED: 'looked at submitted code',
  SUBMISSION_REGRADE_REQUESTED: 'asked to grade a submission again',
  BULK_REGRADE_REQUESTED: 'asked to grade a challenge again',
  SUBMISSION_REGRADED: 'graded a submission again',
};

/** Who looked at the work of other people or changed results. Nobody can change these entries. */
export default function AuditPage() {
  const pages = useInfiniteQuery({
    queryKey: ['audit'],
    queryFn: ({ pageParam, signal }) => fetchAudit(pageParam, signal),
    initialPageParam: null as string | null,
    getNextPageParam: (last) => (last.length < PAGE ? null : last.at(-1)!.id),
    staleTime: 0,
  });
  const entries = pages.data?.pages.flat() ?? [];
  return (
    <div className="admin">
      <AdminNav />
      <h1>Audit log</h1>
      <p>Who looked at the work of another person or changed a result. The entries cannot be changed or deleted.</p>
      {pages.isPending && <p role="status">Loading…</p>}
      {pages.isError && (
        <ErrorBox title="Not available" error={pages.error} busy={pages.isFetching} onRetry={() => pages.refetch()} />
      )}
      {pages.data && entries.length === 0 && <p>There is no entry yet.</p>}
      {entries.length > 0 && (
        <section aria-label="Entries">
          <table>
            <thead>
              <tr>
                <th>When</th>
                <th>Who</th>
                <th>What</th>
                <th>Reason</th>
              </tr>
            </thead>
            <tbody>
              {entries.map((entry) => (
                <tr key={entry.id}>
                  <td>{new Date(entry.at).toLocaleString()}</td>
                  <td>{entry.actorName ?? entry.actorId}</td>
                  <td>
                    {ACTIONS[entry.action] ?? entry.action} <Target entry={entry} />
                  </td>
                  <td className="wrap">{entry.reason ?? ''}</td>
                </tr>
              ))}
            </tbody>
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

function Target({ entry }: { entry: AuditEntry }) {
  const [kind, id = ''] = entry.target.split('/');
  const text = `…${id.slice(-6)}`;
  return kind === 'session' ? <Link to={`/admin/reviews/${id}`}>{text}</Link> : <small title={entry.target}>{text}</small>;
}
