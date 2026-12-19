import { ApiError } from '../api/http';

interface Props {
  title: string;
  error: Error;
  busy: boolean;
  onRetry: () => void;
}

export function ErrorBox({ title, error, busy, onRetry }: Props) {
  return (
    <div role="alert" className="error">
      <h2>{title}</h2>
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
