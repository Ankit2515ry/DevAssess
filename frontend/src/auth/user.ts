import { useQuery } from '@tanstack/react-query';
import { ApiError, getJson } from '../api/http';
import { USER_KEY } from '../api/queryClient';

export interface User {
  id: string;
  displayName: string;
  email: string | null;
  roles: string[];
}

/** The gateway answers this with a redirect, so it needs a normal link, not a router link. */
export const SIGN_IN_URL = '/oauth2/authorization/rj';

/** The signed-in user, or null. */
export function useUser() {
  return useQuery({
    queryKey: USER_KEY,
    queryFn: async ({ signal }) => {
      try {
        return await getJson<User>('/api/v1/me', signal);
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) {
          return null;
        }
        throw error;
      }
    },
  });
}

export async function signOut() {
  const response = await fetch('/logout', { method: 'POST', headers: { 'X-XSRF-TOKEN': csrfToken() } });
  if (!response.ok) {
    throw new ApiError(response.status, 'SIGN_OUT_FAILED', 'Sign-out failed. Please try again.');
  }
}

/** The gateway puts this token in a cookie that JavaScript may read, and expects it as a header. */
function csrfToken() {
  return /(?:^|; )XSRF-TOKEN=([^;]*)/.exec(document.cookie)?.[1] ?? '';
}
