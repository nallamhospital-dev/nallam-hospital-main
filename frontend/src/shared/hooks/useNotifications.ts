import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { fetchInbox, markAllRead, markRead } from '@/shared/api/notifications';

export const INBOX_KEY = ['notifications'] as const;
const LIMIT = 50;
/** A fallback when the live line drops (proxy, sleep); the live line normally wakes us sooner. */
const POLL_MS = 60_000;

export function useInbox() {
  return useQuery({
    queryKey: INBOX_KEY,
    queryFn: () => fetchInbox(LIMIT),
    refetchInterval: POLL_MS,
  });
}

/** Opens the server's live line once per signed-in screen; it only says "look again". */
export function useLiveNotifications() {
  const queryClient = useQueryClient();
  useEffect(() => {
    if (typeof EventSource === 'undefined') return undefined;
    const source = new EventSource('/api/v1/events/stream', { withCredentials: true });
    const refresh = () => {
      void queryClient.invalidateQueries({ queryKey: INBOX_KEY });
    };
    source.addEventListener('notifications', refresh);
    return () => {
      source.removeEventListener('notifications', refresh);
      source.close();
    };
  }, [queryClient]);
}

export function useMarkRead() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: markRead,
    onSettled: () => queryClient.invalidateQueries({ queryKey: INBOX_KEY }),
  });
}

export function useMarkAllRead() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: markAllRead,
    onSettled: () => queryClient.invalidateQueries({ queryKey: INBOX_KEY }),
  });
}
