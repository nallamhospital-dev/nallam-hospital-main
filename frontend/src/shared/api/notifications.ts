import { apiFetch } from './http';

export type Severity = 'critical' | 'warning' | 'info' | 'success';

export interface Notification {
  id: number;
  type: string;
  severity: Severity;
  title: string;
  message: string;
  refType: string | null;
  refId: string | null;
  performedBy: string | null;
  createdAt: string;
  read: boolean;
}

export interface Inbox {
  unread: number;
  items: Notification[];
}

/** The bell checks by itself; this header tells the server it is not the user being active. */
const BACKGROUND = { 'X-HMS-Background': '1' };

export function fetchInbox(limit: number): Promise<Inbox> {
  return apiFetch<Inbox>(`/api/v1/notifications?limit=${String(limit)}`, { headers: BACKGROUND });
}

export function markRead(id: number): Promise<void> {
  return apiFetch<undefined>(`/api/v1/notifications/${String(id)}/read`, { method: 'POST' });
}

export function markAllRead(): Promise<void> {
  return apiFetch<undefined>('/api/v1/notifications/read-all', { method: 'POST' });
}

/** Where a notification's "Open" goes; null when it points at nothing on screen yet. */
export function notificationLink(n: Pick<Notification, 'refType' | 'refId'>): string | null {
  switch (n.refType) {
    case 'USER':
      return '/users';
    case 'SETTING':
    case 'NETWORK':
      return '/settings';
    default:
      return null;
  }
}
