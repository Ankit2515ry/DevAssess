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
  return (await (await request(path, { signal })).json()) as T;
}

/**
 * Sends JSON, or nothing, and returns the JSON answer.
 *
 * @param idempotencyKey the server does the same work only once for the same key
 */
export async function postJson<T>(path: string, body?: unknown, idempotencyKey?: string): Promise<T> {
  const response = await request(path, {
    method: 'POST',
    body: body === undefined ? undefined : JSON.stringify(body),
    headers: {
      ...(body !== undefined && { 'Content-Type': 'application/json' }),
      ...(idempotencyKey && { 'Idempotency-Key': idempotencyKey }),
    },
  });
  return (response.status === 204 ? undefined : await response.json()) as T;
}

/** The gateway puts this token in a cookie that JavaScript may read, and expects it as a header. */
export function csrfToken() {
  return /(?:^|; )XSRF-TOKEN=([^;]*)/.exec(document.cookie)?.[1] ?? '';
}

/** Like fetch, but every answer that is not a success becomes an ApiError. */
export async function request(path: string, init: RequestInit = {}): Promise<Response> {
  const { signal } = init;
  const headers = new Headers(init.headers);
  if (!headers.has('Accept')) {
    headers.set('Accept', 'application/json');
  }
  if (init.method && init.method !== 'GET') {
    headers.set('X-XSRF-TOKEN', csrfToken());
  }
  let response: Response;
  try {
    response = await fetch(path, { ...init, headers });
  } catch (error) {
    if (signal?.aborted) {
      throw error; // we cancelled it ourselves, for example because the filter changed
    }
    throw new ApiError(0, 'UNREACHABLE', UNREACHABLE);
  }
  if (response.ok) {
    return response;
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
