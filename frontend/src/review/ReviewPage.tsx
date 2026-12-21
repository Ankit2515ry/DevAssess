import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { ErrorBox } from '../components/ErrorBox';
import { fetchChat } from '../tutor/api';
import { Messages } from '../tutor/Messages';
import { AdminNav } from './AdminNav';
import { fetchOverviews, fetchSession, fetchSignals, fetchTimeline, type Overview, type Signal } from './api';
import { Player } from './Player';
import { describeSignal, duration } from './replay';
import { Submissions } from './Submissions';

/** One recorded session: what is noticeable, the replay, and the submissions. */
export default function ReviewPage() {
  const id = useParams().sessionId!;
  return <Review key={id} id={id} />;
}

function Review({ id }: { id: string }) {
  const [jump, setJump] = useState<{ at: number } | null>(null); // a new object for every click
  const session = useQuery({ queryKey: ['review', id], queryFn: ({ signal }) => fetchSession(id, signal), staleTime: 0 });
  const timeline = useQuery({
    queryKey: ['recording', id],
    queryFn: ({ signal }) => fetchTimeline(id, signal),
    staleTime: Infinity, // each request is written to the audit log
    gcTime: 0,
  });
  const signals = useQuery({
    queryKey: ['review', id, 'signals'],
    queryFn: ({ signal }) => fetchSignals(id, signal),
    staleTime: 0,
  });
  const submissions = useQuery({
    queryKey: ['review', id, 'submissions'],
    queryFn: ({ signal }) => fetchOverviews(id, signal),
    staleTime: 0,
    refetchInterval: ({ state }) =>
      state.data?.some(({ submission }) => ['QUEUED', 'RUNNING', 'SNAPSHOTTING'].includes(submission.status)) ? 2000 : false,
  });
  const chat = useQuery({
    queryKey: ['tutor-chat', id],
    queryFn: ({ signal }) => fetchChat(id, signal),
    staleTime: Infinity, // also written to the audit log
    gcTime: 0,
  });
  const data = session.data?.session;
  const start = data ? Date.parse(data.startedAt ?? data.createdAt) : 0;

  return (
    <div className="admin review">
      <AdminNav />
      <p>
        <Link to={data?.contestSlug ? `/admin/reviews?contest=${data.contestSlug}` : '/admin/reviews'}>All sessions</Link>
      </p>
      <h1>{data ? `${session.data!.userName ?? 'Unknown'}: ${data.challengeSlug}` : 'Review'}</h1>
      {session.isError && (
        <ErrorBox
          title="The recording is not available"
          error={session.error}
          busy={session.isFetching}
          onRetry={() => session.refetch()}
        />
      )}
      {data && (
        <p className="facts">
          {data.contestSlug ? `Contest ${data.contestSlug}` : 'Timed session'}, {data.stackProfile}, started{' '}
          {new Date(start).toLocaleString()},{' '}
          {data.endedAt ? `${duration((Date.parse(data.endedAt) - start) / 1000)} long` : 'still running'}
        </p>
      )}

      <section aria-label="Noticeable">
        <h2>Noticeable</h2>
        <p className="facts">
          These are reasons to look, not proof of anything. Pasting your own code or reading documentation is normal.
        </p>
        <Noticeable
          signals={signals.data}
          submissions={submissions.data}
          unavailable={signals.isError || submissions.isError}
          onShow={(at) => setJump({ at: Date.parse(at) })}
        />
      </section>

      <section aria-label="Replay">
        <h2>Replay</h2>
        {timeline.isPending && <p role="status">Loading the recording…</p>}
        {timeline.isError && (
          <ErrorBox
            title="The recording could not be loaded"
            error={timeline.error}
            busy={timeline.isFetching}
            onRetry={() => timeline.refetch()}
          />
        )}
        {timeline.data?.length === 0 && <p>Nothing was recorded in this session.</p>}
        {timeline.data && timeline.data.length > 0 && (
          <Player
            key={timeline.dataUpdatedAt}
            events={timeline.data}
            submissions={submissions.data?.map(({ submission }) => submission.submittedAt) ?? []}
            jump={jump}
          />
        )}
        {data && !data.endedAt && (
          <button type="button" disabled={timeline.isFetching} onClick={() => timeline.refetch()}>
            Load the newest events
          </button>
        )}
      </section>

      <section aria-label="Tutor">
        <h2>Chat with the tutor</h2>
        {chat.isError && (
          <ErrorBox
            title="The chat is not available. The service for the tutor may not be running"
            error={chat.error}
            busy={chat.isFetching}
            onRetry={() => chat.refetch()}
          />
        )}
        {chat.data?.length === 0 && <p>No questions to the tutor.</p>}
        {chat.data && chat.data.length > 0 && <Messages messages={chat.data} person={session.data?.userName ?? 'Candidate'} />}
      </section>

      <section aria-label="Submissions">
        <h2>Submissions</h2>
        {submissions.isError && (
          <ErrorBox
            title="The submissions could not be loaded"
            error={submissions.error}
            busy={submissions.isFetching}
            onRetry={() => submissions.refetch()}
          />
        )}
        {submissions.data && <Submissions list={submissions.data} />}
      </section>
    </div>
  );
}

function Noticeable({
  signals,
  submissions,
  unavailable,
  onShow,
}: {
  signals?: Signal[];
  submissions?: Overview[];
  unavailable: boolean;
  onShow: (at: string) => void;
}) {
  const changed = submissions?.filter((s) => s.integrityFlags.length > 0) ?? [];
  const similar = submissions?.flatMap((s) => s.similar) ?? [];
  const nothing = signals?.length === 0 && submissions && changed.length === 0 && similar.length === 0;
  return (
    <>
      {unavailable && <p role="alert">A part of this list is not available right now.</p>}
      {nothing && <p>Nothing.</p>}
      <ul className="signals">
        {changed.map(({ submission }) => (
          <li key={submission.id}>
            <strong>Something changed the results of the tests</strong> in the submission of{' '}
            {new Date(submission.submittedAt).toLocaleTimeString()}. See its tests below.
          </li>
        ))}
        {similar.map((other) => (
          <li key={other.submissionId}>
            {other.percent} % of the code is also in a submission of another person in this contest.{' '}
            <Link to={`/admin/reviews/${other.sessionId}`}>Open that session</Link>
          </li>
        ))}
        {signals?.map((signal, index) => (
          <li key={index}>
            <button type="button" onClick={() => onShow(signal.at)}>
              {new Date(signal.at).toLocaleTimeString()}
            </button>{' '}
            {describeSignal(signal)}
          </li>
        ))}
      </ul>
    </>
  );
}
