import { useInfiniteQuery } from '@tanstack/react-query';
import { useSearchParams } from 'react-router';
import { ApiError } from '../api/http';
import { type CatalogFilter, type Challenge, DIFFICULTIES, fetchChallenges, STACKS } from './api';

export function CatalogPage() {
  // The filters live in the address bar, so a filtered list can be reloaded and shared.
  const [params, setParams] = useSearchParams();
  const filter: CatalogFilter = {
    stack: params.get('stack') ?? '',
    difficulty: params.get('difficulty') ?? '',
    tag: params.get('tag') ?? '',
  };

  function setFilter(name: keyof CatalogFilter, value: string) {
    setParams((previous) => {
      const next = new URLSearchParams(previous);
      if (value) {
        next.set(name, value);
      } else {
        next.delete(name);
      }
      return next;
    });
  }

  // TanStack Query keeps every loaded page. A different filter is a different key, so a new list.
  const catalog = useInfiniteQuery({
    queryKey: ['challenges', filter],
    queryFn: ({ pageParam, signal }) => fetchChallenges(filter, pageParam, signal),
    initialPageParam: null as string | null,
    getNextPageParam: (lastPage) => lastPage.nextCursor,
  });
  const challenges = catalog.data?.pages.flatMap((page) => page.items) ?? [];

  return (
    <>
      <h1>Challenges</h1>
      <div className="filters">
        <label>
          Stack
          <select value={filter.stack} onChange={(e) => setFilter('stack', e.target.value)}>
            <option value="">All stacks</option>
            {Object.entries(STACKS).map(([id, name]) => (
              <option key={id} value={id}>
                {name}
              </option>
            ))}
          </select>
        </label>
        <label>
          Difficulty
          <select value={filter.difficulty} onChange={(e) => setFilter('difficulty', e.target.value)}>
            <option value="">All levels</option>
            {DIFFICULTIES.map((difficulty) => (
              <option key={difficulty} value={difficulty}>
                {label(difficulty)}
              </option>
            ))}
          </select>
        </label>
        {filter.tag && (
          <button type="button" className="tag selected" onClick={() => setFilter('tag', '')}>
            {filter.tag} <span aria-hidden="true">×</span>
            <span className="visually-hidden">remove tag filter</span>
          </button>
        )}
      </div>

      {catalog.isPending && <p role="status">Loading challenges…</p>}
      {catalog.isSuccess && challenges.length === 0 && <p role="status">No challenges match these filters.</p>}
      <ul className="challenges">
        {challenges.map((challenge) => (
          <ChallengeCard key={challenge.slug} challenge={challenge} onTag={(tag) => setFilter('tag', tag)} />
        ))}
      </ul>

      {catalog.isError ? (
        <ErrorBox
          error={catalog.error}
          busy={catalog.isFetching}
          onRetry={() => (catalog.isFetchNextPageError ? catalog.fetchNextPage() : catalog.refetch())}
        />
      ) : (
        catalog.hasNextPage && (
          <button type="button" disabled={catalog.isFetchingNextPage} onClick={() => catalog.fetchNextPage()}>
            {catalog.isFetchingNextPage ? 'Loading…' : 'Load more'}
          </button>
        )
      )}
    </>
  );
}

function ChallengeCard({ challenge, onTag }: { challenge: Challenge; onTag: (tag: string) => void }) {
  return (
    <li className="challenge">
      <div className="challenge-title">
        <h2>{challenge.title}</h2>
        <span className={`difficulty ${challenge.difficulty.toLowerCase()}`}>{label(challenge.difficulty)}</span>
      </div>
      <p>
        {challenge.stacks.map((stack) => STACKS[stack] ?? stack).join(', ')}, {challenge.timeLimitMinutes} minutes
      </p>
      <div className="tags">
        {challenge.tags.map((tag) => (
          <button type="button" key={tag} className="tag" onClick={() => onTag(tag)}>
            {tag}
          </button>
        ))}
      </div>
    </li>
  );
}

function ErrorBox({ error, busy, onRetry }: { error: Error; busy: boolean; onRetry: () => void }) {
  return (
    <div role="alert" className="error">
      <h2>The challenges could not be loaded</h2>
      <p>{error instanceof ApiError ? error.message : 'Something went wrong.'}</p>
      {error instanceof ApiError && error.traceId && (
        <p className="trace">
          Trace ID: <code>{error.traceId}</code>
        </p>
      )}
      <button type="button" disabled={busy} onClick={onRetry}>
        {busy ? 'Trying…' : 'Try again'}
      </button>
    </div>
  );
}

function label(value: string) {
  return value.charAt(0) + value.slice(1).toLowerCase();
}
