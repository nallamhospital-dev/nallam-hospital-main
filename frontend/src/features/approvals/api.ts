import { apiFetch } from '@/shared/api/http';

export interface ApprovalItem {
  id: number;
  type: string;
  typeLabel: string;
  refType: string;
  refId: number;
  refLabel: string | null;
  amount: number | null;
  pct: number | null;
  reason: string;
  snapshot: Record<string, string>;
  requestedBy: string;
  requestedAt: string;
  version: number;
}

export interface ApprovalInbox {
  items: ApprovalItem[];
  totalAmount: number;
  types: { type: string; label: string; count: number }[];
}

export const APPROVALS_KEY = ['approvals'] as const;

export const fetchInbox = () => apiFetch<ApprovalInbox>('/api/v1/approvals');
export const fetchCount = () => apiFetch<{ count: number }>('/api/v1/approvals/count');

export const decide = (id: number, approve: boolean, version: number, note: string) =>
  apiFetch<undefined>(`/api/v1/approvals/${String(id)}/${approve ? 'approve' : 'reject'}`, {
    method: 'POST',
    body: { version, note },
  });
