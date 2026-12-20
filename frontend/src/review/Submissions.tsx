import { useQuery } from '@tanstack/react-query';
import { lazy, Suspense, useState } from 'react';
import { ErrorBox } from '../components/ErrorBox';
import { fetchCode, fetchReview, gradeAgain, type Overview } from './api';
import { ReasonForm } from './ReasonForm';
import { points } from './ReviewsPage';

const TextDiff = lazy(() => import('../ide/TextDiff').then((module) => ({ default: module.TextDiff })));
const KINDS: Record<string, string> = { VISIBLE: 'visible', HIDDEN: 'hidden', CANARY: 'control' };
/** A canary always fails. If it does not, somebody changed the results. */
const isGood = ({ visibility, status }: { visibility: string; status: string }) =>
  status === (visibility === 'CANARY' ? 'FAILED' : 'PASSED');
const NAMES = { NEW: 'new', MODIFIED: 'changed', DELETED: 'deleted' };

export function Submissions({ list }: { list: Overview[] }) {
  const [chosen, setChosen] = useState<string | null>(null);
  if (list.length === 0) {
    return <p>Nothing was submitted.</p>;
  }
  return (
    <>
      <table>
        <thead>
          <tr>
            <th>Submitted</th>
            <th>State</th>
            <th>Points</th>
            <th>Hidden tests</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {list.map(({ submission, graderRevision }) => (
            <tr key={submission.id}>
              <td>
                {new Date(submission.submittedAt).toLocaleString()}
                {submission.source === 'AUTO_EXPIRY' && ' (automatically)'}
              </td>
              <td>{submission.status === 'GRADED' ? 'graded' : submission.status.toLowerCase()}</td>
              <td>
                {points(submission.score)} of {points(submission.maxScore)}
              </td>
              <td>{graderRevision === null ? '–' : `revision ${graderRevision}`}</td>
              <td>
                <button
                  type="button"
                  aria-expanded={chosen === submission.id}
                  onClick={() => setChosen(chosen === submission.id ? null : submission.id)}
                >
                  {chosen === submission.id ? 'Close' : 'Details'}
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {chosen && <Details key={chosen} overview={list.find((o) => o.submission.id === chosen)!} />}
    </>
  );
}

function Details({ overview }: { overview: Overview }) {
  const { id, status, score } = overview.submission;
  const [code, setCode] = useState(false);
  const review = useQuery({
    // A new result is another key, so the page loads it once. Every request is written to the audit log.
    queryKey: ['review-submission', id, status, overview.graderRevision, score],
    queryFn: ({ signal }) => fetchReview(id, signal),
    staleTime: Infinity,
    placeholderData: (before) => before,
  });
  if (!review.data) {
    return review.isError ? (
      <ErrorBox title="Not available" error={review.error} busy={review.isFetching} onRetry={() => review.refetch()} />
    ) : (
      <p role="status">Loading…</p>
    );
  }
  const { tests, outcome, buildLog, ignoredFiles, attempts, regrades } = review.data;
  return (
    <div className="submission-review">
      {tests.length > 0 && (
        <table aria-label="Tests">
          <thead>
            <tr>
              <th>Test</th>
              <th>Kind</th>
              <th>Result</th>
            </tr>
          </thead>
          <tbody>
            {tests.map((test) => (
              <tr key={test.testId}>
                <td className="wrap">
                  {test.displayName}
                  {test.message && !isGood(test) && <code className="message">{test.message}</code>}
                </td>
                <td>{KINDS[test.visibility] ?? test.visibility}</td>
                <td className={isGood(test) ? 'good' : 'bad'}>
                  {test.status.toLowerCase()}
                  {test.visibility === 'CANARY' && (isGood(test) ? ', as it must' : ', but it must fail')}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {ignoredFiles.length > 0 && <p>Changed files that were not graded: {ignoredFiles.join(', ')}</p>}
      {buildLog && (
        <details>
          <summary>Output of the build{outcome && outcome !== 'COMPLETED' ? ` (${outcome})` : ''}</summary>
          <pre>{buildLog}</pre>
        </details>
      )}

      <h3>History</h3>
      <ul>
        {attempts.map((a) => (
          <li key={a.attempt}>
            {new Date(a.finishedAt ?? a.startedAt).toLocaleString()}: hidden tests in revision {a.graderRevision},{' '}
            {a.score === null ? 'no result' : `${points(a.score)} of ${points(a.maxScore)} points`}
          </li>
        ))}
      </ul>
      {regrades.length > 0 && (
        <ul aria-label="Graded again">
          {regrades.map((r) => (
            <li key={r.regradeId}>
              {new Date(r.requestedAt).toLocaleString()}: graded again because “{r.reason}”,{' '}
              {r.scoreAfter === null
                ? r.status.toLowerCase()
                : `${points(r.scoreBefore)} became ${points(r.scoreAfter)} points`}
            </li>
          ))}
        </ul>
      )}
      <ReasonForm button="Grade again" onSend={(reason, key) => gradeAgain(id, reason, key)} />

      <h3>Code</h3>
      {code ? (
        <Code submissionId={id} />
      ) : (
        <button type="button" onClick={() => setCode(true)}>
          Show the changes
        </button>
      )}
    </div>
  );
}

/** The submitted files, compared with the starter files. */
function Code({ submissionId }: { submissionId: string }) {
  const [chosen, setChosen] = useState<string | null>(null);
  const changes = useQuery({
    queryKey: ['review-code', submissionId],
    queryFn: ({ signal }) => fetchCode(submissionId, signal),
    staleTime: Infinity,
  });
  if (!changes.data) {
    return changes.isError ? (
      <ErrorBox title="Not available" error={changes.error} busy={changes.isFetching} onRetry={() => changes.refetch()} />
    ) : (
      <p role="status">Comparing…</p>
    );
  }
  const file = changes.data.find((change) => change.path === chosen) ?? changes.data[0];
  if (!file) {
    return <p>No file was changed.</p>;
  }
  return (
    <div className="changes in-page">
      <div className="change-list">
        <ul aria-label="Changed files">
          {changes.data.map((change) => (
            <li key={change.path}>
              <button
                type="button"
                className={change === file ? 'selected' : undefined}
                aria-pressed={change === file}
                onClick={() => setChosen(change.path)}
              >
                <span className="name">{change.path}</span>
                <span className={`badge ${change.change.toLowerCase()}`}>{NAMES[change.change]}</span>
              </button>
            </li>
          ))}
        </ul>
      </div>
      <div className="change-text">
        {file.binary ? (
          <p className="hint">This file is not text, or it is too large.</p>
        ) : (
          <Suspense fallback={<p className="hint">Loading the editor…</p>}>
            <TextDiff key={file.path} path={file.path} original={file.before ?? ''} modified={file.after ?? ''} />
          </Suspense>
        )}
      </div>
    </div>
  );
}
