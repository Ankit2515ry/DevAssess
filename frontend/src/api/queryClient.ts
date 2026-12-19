import { QueryCache, QueryClient } from '@tanstack/react-query';
import { ApiError, shouldRetry } from './http';

export const USER_KEY = ['user'];

export function createQueryClient(retry: boolean | typeof shouldRetry = shouldRetry) {
  const client: QueryClient = new QueryClient({
    defaultOptions: { queries: { retry, staleTime: 30_000 } },
    queryCache: new QueryCache({
      // Any request can discover that the session has ended. Then show the sign-in page.
      onError: (error) => {
        if (error instanceof ApiError && error.status === 401) {
          client.setQueryData(USER_KEY, null);
        }
      },
    }),
  });
  return client;
}
