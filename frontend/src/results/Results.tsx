import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { ErrorBox } from '../components/ErrorBox';
import {
  eventsUrl,
  fetchSubmission,
  fetchSubmissions,
  isFinished,
  submissionsKey,
  type GradedTest,
  type Submission,
  type SubmissionDetails,
} from './api';

/**
 * The submissions of a session: the newest one, and a list if there are more.
 *
 * @param expectMore a submission may still arrive, for example because the time is just over
 */
export function Results({ sessionId, expectMore = false }: { sessionId: string; expectMore?: boolean }) {
  const [chosen, setChosen] = useState<string | null>(null);
  const list = useQuery({
    queryKey: submissionsKey(sessionId),
    queryFn: ({ signal }) => fetchSubmissions(sessionId, signal),
    staleTime: 0,
    refetchInterval: ({ state }) => (expectMore && !state.data?.length ? 2000 : false),
  });
  const { refetch } = list;
  useEffect(() => {
    if (!expectMore) {
      void refetch(); // the submission may have arrived after the last look
    }
  }, [expectMore, refetch]);
  const newest = list.data?.[0]?.id;
  useEffect(() => setChosen(null), [newest]); // a new submission is more interesting than an old one

  if (list.isPending) {
    return <p role="status">Loading the results…</p>;
  }
  if (!list.data) {
    return (
      <ErrorBox
        title="The results could not be loaded"
        error={list.error!}
        busy={list.isFetching}
        onRetry={() => list.refetch()}
      />
    );
  }
  if (!newest) {
    return <p role="status">{expectMore ? 'Waiting for your submission…' : 'Nothing was submitted.'}</p>;
  }
  const shown = chosen ?? newest;
  return (
    <div className="submissions">
      {list.data.length > 1 && (
        <label>
          Submission{' '}
          <select value={shown} onChange={(e) => setChosen(e.target.value)}>
            {list.data.map((submission, index) => (
              <option key={submission.id} value={submission.id}>
                {list.data.length - index}: {shortState(submission)}
              </option>
            ))}
          </select>
        </label>
      )}
      <OneSubmission key={shown} id={shown} sessionId={sessionId} />
    </div>
  );
}

function OneSubmission({ id, sessionId }: { id: string; sessionId: string }) {
  const queryClient = useQueryClient();
  const details = useQuery({
    queryKey: ['submission', id],
    queryFn: ({ signal }) => fetchSubmission(id, signal),
    staleTime: 0,
    // Only in case the events below do not arrive
    refetchInterval: ({ state }) => (state.data && isFinished(state.data.submission) ? false : 10_000),
  });
  const { refetch } = details;
  const finished = details.data !== undefined && isFinished(details.data.submission);
  const loaded = details.data !== undefined;

  useEffect(() => {
    if (!loaded) {
      return;
    }
    if (finished) {
      void queryClient.invalidateQueries({ queryKey: submissionsKey(sessionId) }); // the list shows the score too
      return;
    }
    // The server says that something changed, then we load it. After a lost connection, the browser
    // connects again by itself, and the server sends the current state first.
    const events = new EventSource(eventsUrl(id));
    const changed = () => void refetch();
    events.addEventListener('status', changed);
    events.addEventListener('graded', changed);
    return () => events.close();
  }, [id, sessionId, loaded, finished, refetch, queryClient]);

  if (details.isPending) {
    return <p role="status">Loading the result…</p>;
  }
  if (!details.data) {
    return (
      <ErrorBox
        title="The result could not be loaded"
        error={details.error!}
        busy={details.isFetching}
        onRetry={() => refetch()}
      />
    );
  }
  const { submission } = details.data;
  if (submission.status === 'GRADED') {
    return <Graded details={details.data} />;
  }
  if (submission.score !== null && !finished) {
    return (
      <p role="status" className="progress">
        Your submission is graded again. Until this is done, your result stays {points(submission.score)} of{' '}
        {points(submission.maxScore)} points.
      </p>
    );
  }
  return (
    <p role={finished ? 'alert' : 'status'} className={finished ? 'error' : 'progress'}>
      {stateText(submission)}
    </p>
  );
}

function Graded({ details }: { details: SubmissionDetails }) {
  const { submission, outcome, categories, tests, buildLog, ignoredFiles, integrityWarning } = details;
  const hidden = tests.filter((test) => test.hidden);
  const visible = tests.filter((test) => !test.hidden);
  return (
    <>
      <p role="status" className="score">
        <strong>{points(submission.score)}</strong> of {points(submission.maxScore)} points
      </p>
      {outcome && OUTCOMES[outcome] && <p className="outcome">{OUTCOMES[outcome]}</p>}
      {integrityWarning && (
        <p role="alert" className="error">
          Something changed the results of the tests. A person will look at this submission.
        </p>
      )}
      {categories && (
        <dl className="categories">
          {Object.entries(categories).map(([name, { score, max }]) => (
            <div key={name}>
              <dt>{words(name)}</dt>
              <dd>
                <meter min={0} max={max || 1} value={score} aria-label={words(name)} />
                {points(score)} / {points(max)}
              </dd>
            </div>
          ))}
        </dl>
      )}
      {hidden.length > 0 && <TestList title="Hidden tests" tests={hidden} />}
      {visible.length > 0 && <TestList title="Visible tests" tests={visible} />}
      {ignoredFiles.length > 0 && (
        <details>
          <summary>Changed files that were not graded: {ignoredFiles.length}</summary>
          <p>The ticket does not allow changes there, so the original files were used.</p>
          <ul className="ignored">
            {ignoredFiles.map((path) => (
              <li key={path}>{path}</li>
            ))}
          </ul>
        </details>
      )}
      {buildLog && (
        <details open={outcome !== 'COMPLETED'}>
          <summary>Output of the build</summary>
          <pre>{buildLog}</pre>
        </details>
      )}
    </>
  );
}

function TestList({ title, tests }: { title: string; tests: GradedTest[] }) {
  return (
    <section>
      <h2>{title}</h2>
      <ul className="results" aria-label={title}>
        {tests.map((test, index) => {
          const passed = test.status === 'PASSED';
          const result = passed ? 'passed' : test.status === 'MISSING' ? 'did not run' : 'failed';
          return (
            <li key={index} className={passed ? 'passed' : 'failed'}>
              <span className="mark" role="img" aria-label={result}>
                {passed ? '✓' : '✗'}
              </span>
              <span>
                {test.name}
                {test.status === 'MISSING' && <small> did not run</small>}
                {test.message && <code className="message">{test.message}</code>}
              </span>
              <small>{test.category && words(test.category)}</small>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

const OUTCOMES: Record<string, string> = {
  BUILD_FAILED: 'Your code does not compile, so no test could run. The output of the build shows why.',
  BUILD_TIMEOUT: 'Building your code took too long, so no test could run.',
  HIDDEN_COMPILE_FAILED:
    'The hidden tests do not fit your code. Check that you kept the names of classes and methods from the ticket.',
  APP_START_TIMEOUT: 'Your application was built, but it did not start, so no test could run.',
};

function stateText({ status, phase, failureReason }: Submission) {
  switch (status) {
    case 'SNAPSHOTTING':
      return 'Storing your files…';
    case 'QUEUED':
      return 'Your files are stored. Waiting for a free grader…';
    case 'RUNNING':
      return phase === 'tests' ? 'Running the hidden tests…' : 'Building your code…';
    case 'REJECTED':
      return `Not submitted: ${failureReason}`;
    default:
      return 'The grading failed because of a problem on our side. Your files are stored.';
  }
}

function shortState(submission: Submission) {
  if (submission.status === 'GRADED') {
    return `${points(submission.score)} points`;
  }
  return isFinished(submission) ? 'not graded' : 'in progress';
}

const points = (value: number | null) => String(Math.round((value ?? 0) * 10) / 10);
const words = (name: string) => (name.charAt(0).toUpperCase() + name.slice(1)).replace(/[-_]/g, ' ');
