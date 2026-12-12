import { apiFetch } from '@/shared/api/http';

export interface AuditRow {
  id: number;
  at: string;
  userId: number | null;
  username: string | null;
  fullName: string | null;
  action: string;
  entity: string;
  entityId: string | null;
  details: string | null;
  ip: string | null;
  workstation: string | null;
}

export interface AuditPage {
  rows: AuditRow[];
  total: number;
  page: number;
  size: number;
}

export interface AuditChoices {
  users: { id: number; username: string; fullName: string }[];
  actions: string[];
  entities: string[];
}

export interface AuditFilter {
  from: string;
  to: string;
  userId: string;
  action: string;
  entity: string;
  reference: string;
}

export function auditQuery(filter: AuditFilter, extra: Record<string, string> = {}): string {
  const params = new URLSearchParams();
  for (const [k, v] of Object.entries({ ...filter, ...extra })) {
    if (v.trim()) params.set(k, v.trim());
  }
  return params.toString();
}

export const fetchAuditPage = (filter: AuditFilter, page: number, signal?: AbortSignal) =>
  apiFetch<AuditPage>(
    `/api/v1/audit-logs?${auditQuery(filter, { page: String(page) })}`,
    signal ? { signal } : {},
  );

export const fetchAuditChoices = (signal?: AbortSignal) =>
  apiFetch<AuditChoices>('/api/v1/audit-logs/choices', signal ? { signal } : {});

export const fetchChainStatus = (signal?: AbortSignal) =>
  apiFetch<{ verified: boolean; firstBrokenId: number | null }>(
    '/api/v1/audit-logs/chain',
    signal ? { signal } : {},
  );

/** "USER_SIGNED_IN" → "User signed in", as the demo's tags read. */
export function actionLabel(action: string): string {
  const words = action.toLowerCase().replace(/_/g, ' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}
