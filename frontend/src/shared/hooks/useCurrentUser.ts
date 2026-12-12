import { useQuery } from '@tanstack/react-query';
import { ApiRequestError } from '@/shared/api/http';
import { fetchMe, type Me } from '@/shared/api/auth';

export const CURRENT_USER_KEY = ['auth', 'me'] as const;

/** The signed-in user, or null when there is no full or half session. */
export function useCurrentUser() {
  return useQuery<Me | null>({
    queryKey: CURRENT_USER_KEY,
    queryFn: async ({ signal }) => {
      try {
        return await fetchMe(signal);
      } catch (error) {
        if (error instanceof ApiRequestError && error.status === 401) return null;
        throw error;
      }
    },
    staleTime: Infinity,
  });
}

export function hasPermission(me: Me | null | undefined, code: string): boolean {
  return me?.permissions.includes(code) ?? false;
}
