import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { ErrorBox } from '../components/ErrorBox';
import { AdminNav } from './AdminNav';
import { fetchRegrades, fetchVersions, gradeAllAgain } from './api';
import { ReasonForm } from './ReasonForm';

/** After a mistake in the hidden tests: grade all submissions of a challenge again. */
export default function RegradesPage() {
  const [chosen, setChosen] = useState<string | null>(null);
  const regrades = useQuery({
    queryKey: ['review', 'regrades'],
    queryFn: ({ signal }) => fetchRegrades(signal),
    staleTime: 0,
    refetchInterval: ({ state }) => (state.data?.some((r) => r.done + r.failed < r.total) ? 2000 : false),
  });
  const finished = regrades.data?.reduce((sum, r) => sum + r.done + r.failed, 0) ?? 0;
  const versions = useQuery({
    queryKey: ['review', 'versions', finished], // each new result can bring a challenge up to date
    queryFn: ({ signal }) => fetchVersions(signal),
    staleTime: 0,
    placeholderData: (before) => before,
  });
  return (
    <div className="admin">
      <AdminNav />
      <h1>Grade again</h1>
      <p>
        When you publish corrected hidden tests with <code>dev/challenge.sh publish</code>, results that exist do not
        change by themselves. Here you grade them again. People whose points change get a message, and finished contests
        get a new ranking.
      </p>
      <section aria-label="Challenges">
        <h2>Challenges with submissions</h2>
        {versions.isPending && <p role="status">Loading…</p>}
        {versions.isError && (
          <ErrorBox title="Not available" error={versions.error} busy={versions.isFetching} onRetry={() => versions.refetch()} />
        )}
        {versions.data?.length === 0 && <p>Nothing was submitted yet.</p>}
        {versions.data && versions.data.length > 0 && (
          <table>
            <thead>
              <tr>
                <th>Challenge</th>
                <th>Stack</th>
                <th>Submissions</th>
                <th>Hidden tests</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {versions.data.map(({ version, latestRevision, outdated }) => {
                const id = version.challengeVersionId;
                return (
                  <tr key={`${id} ${version.stackProfile}`}>
                    <td>{version.slug ?? id}</td>
                    <td>{version.stackProfile}</td>
                    <td>{version.submissions}</td>
                    <td className={outdated ? 'bad' : undefined}>
                      {outdated ? `revision ${latestRevision} is newer` : latestRevision === null ? 'unknown' : 'up to date'}
                    </td>
                    <td>
                      {outdated && (
                        <button type="button" aria-expanded={chosen === id} onClick={() => setChosen(chosen === id ? null : id)}>
                          Grade again…
                        </button>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
        {versions.data?.some((v) => v.outdated && v.version.challengeVersionId === chosen) && (
          <ReasonForm
            key={chosen}
            button="Grade all again"
            onSend={(reason, key) => gradeAllAgain(chosen!, reason, key)}
          />
        )}
      </section>
      <section aria-label="History">
        <h2>History</h2>
        {regrades.isError && (
          <ErrorBox title="Not available" error={regrades.error} busy={regrades.isFetching} onRetry={() => regrades.refetch()} />
        )}
        {regrades.data?.length === 0 && <p>Nothing was graded again yet.</p>}
        {regrades.data && regrades.data.length > 0 && (
          <table>
            <thead>
              <tr>
                <th>When</th>
                <th>Challenge</th>
                <th>Progress</th>
                <th>Changed results</th>
                <th>Reason</th>
              </tr>
            </thead>
            <tbody>
              {regrades.data.map((r) => (
                <tr key={r.id}>
                  <td>{new Date(r.requestedAt).toLocaleString()}</td>
                  <td>{r.slug ?? '–'}</td>
                  <td>
                    {r.done} of {r.total}
                    {r.failed > 0 && `, ${r.failed} failed (the old result stays)`}
                  </td>
                  <td>{r.changed}</td>
                  <td className="wrap">{r.reason}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </div>
  );
}
