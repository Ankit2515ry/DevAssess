import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router';
import { createContest, fetchChoices } from './api';

/** The value of a datetime-local field: the local time, without a zone. */
export const toLocalInput = (time: Date) =>
  new Date(time.getTime() - time.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);

export const toSlug = (title: string) =>
  title
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-|-$/g, '')
    .slice(0, 100);

export default function NewContestPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [title, setTitle] = useState('');
  const [start, setStart] = useState(() => toLocalInput(new Date(Date.now() + 10 * 60_000)));
  const [minutes, setMinutes] = useState(60);
  const [freeze, setFreeze] = useState(10);
  const [places, setPlaces] = useState('');
  const [points, setPoints] = useState<Record<string, number>>({}); // the chosen challenges, in this order
  const challenges = useQuery({
    queryKey: ['challenges', 'for-contest'],
    queryFn: ({ signal }) => fetchChoices(signal),
  });
  const create = useMutation({
    mutationFn: createContest,
    onSuccess: ({ contest }) => {
      void queryClient.invalidateQueries({ queryKey: ['contests'] });
      return navigate(`/contests/${contest.slug}`);
    },
  });

  function submit(event: FormEvent) {
    event.preventDefault();
    const startsAt = new Date(start);
    const endsAt = new Date(startsAt.getTime() + minutes * 60_000);
    create.mutate({
      slug: toSlug(title),
      title,
      startsAt: startsAt.toISOString(),
      endsAt: endsAt.toISOString(),
      freezeAt: freeze > 0 ? new Date(endsAt.getTime() - freeze * 60_000).toISOString() : null,
      maxParticipants: places === '' ? null : Number(places),
      problems: Object.entries(points).map(([challengeSlug, worth]) => ({ challengeSlug, points: worth })),
    });
  }

  function choose(slug: string, chosen: boolean) {
    setPoints(({ [slug]: _, ...others }) => (chosen ? { ...others, [slug]: 100 } : others));
  }

  return (
    <>
      <p>
        <Link to="/contests">All contests</Link>
      </p>
      <h1>New contest</h1>
      <form className="contest-form" onSubmit={submit}>
        <label>
          Title
          <input required maxLength={120} value={title} onChange={(e) => setTitle(e.target.value)} />
        </label>
        <label>
          Start (your local time)
          <input required type="datetime-local" value={start} onChange={(e) => setStart(e.target.value)} />
        </label>
        <label>
          Duration in minutes
          <input required type="number" min={1} max={1440} value={minutes} onChange={(e) => setMinutes(Number(e.target.value))} />
        </label>
        <label>
          Freeze the ranking for the last … minutes (0 = never)
          <input required type="number" min={0} max={minutes - 1} value={freeze} onChange={(e) => setFreeze(Number(e.target.value))} />
        </label>
        <label>
          Places (empty = no limit)
          <input type="number" min={1} max={10000} value={places} onChange={(e) => setPlaces(e.target.value)} />
        </label>
        <fieldset>
          <legend>Problems</legend>
          {challenges.isPending && <p role="status">Loading the challenges…</p>}
          {challenges.isError && <p role="alert">{challenges.error.message}</p>}
          {challenges.data?.items.map(({ slug, title: name }) => (
            <div key={slug} className="choice">
              <label>
                <input type="checkbox" checked={slug in points} onChange={(e) => choose(slug, e.target.checked)} /> {name}
              </label>
              {slug in points && (
                <label>
                  Points{' '}
                  <input
                    required
                    type="number"
                    min={1}
                    max={1000}
                    value={points[slug]}
                    onChange={(e) => setPoints({ ...points, [slug]: Number(e.target.value) })}
                  />
                </label>
              )}
            </div>
          ))}
        </fieldset>
        {create.isError && (
          <p role="alert" className="error">
            {create.error.message}
          </p>
        )}
        <button
          type="submit"
          className="primary"
          disabled={create.isPending || toSlug(title) === '' || Object.keys(points).length === 0}
        >
          {create.isPending ? 'Creating…' : 'Create the contest'}
        </button>
      </form>
    </>
  );
}
