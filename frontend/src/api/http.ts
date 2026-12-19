/** An error answer from our API, or no usable answer at all. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly traceId?: string,
  ) {
    super(message);
  }
}

/** The fields of a Problem Details answer (RFC 9457) that we use. */
interface Problem {
  title?: string;
  detail?: string;
  code?: string;
  traceId?: string;
}

const UNREACHABLE = 'We could not reach the server. Check that it is running, then try again.';

export async function getJson<T>(path: string, signal?: AbortSignal): Promise<T> {
  let response: Response;
  try {
    response = await fetch(path, { signal, headers: { Accept: 'application/json' } });
  } catch (error) {
    if (signal?.aborted) {
      throw error; // we cancelled it ourselves, for example because the filter changed
    }
    throw new ApiError(0, 'UNREACHABLE', UNREACHABLE);
  }
  if (response.ok) {
    return (await response.json()) as T;
  }
  if (response.headers.get('content-type')?.includes('application/problem+json')) {
    const problem = (await response.json()) as Problem;
    throw new ApiError(
      response.status,
      problem.code ?? 'UNKNOWN',
      problem.detail ?? problem.title ?? 'Something went wrong.',
      problem.traceId,
    );
  }
  // Not written by our API: the dev server answers like this when the gateway is down.
  throw new ApiError(response.status, 'UNREACHABLE', UNREACHABLE);
}

/** Try again once after a server problem. A 4xx answer would be the same the second time. */
export function shouldRetry(failures: number, error: Error): boolean {
  const clientMistake = error instanceof ApiError && error.status >= 400 && error.status < 500;
  return failures < 1 && !clientMistake;
}
