import { apiFetch } from '@/shared/api/http';
import type { BadgeTone } from '@/shared/ui/Badge';

export type ItemStatus =
  'REQUESTED' | 'BILLED' | 'PAID' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED';

/** One unit of a service or test (D-056), with the K08 access label worked out by the server. */
export interface ServiceItem {
  id: number;
  kind: 'SERVICE' | 'LAB';
  status: ItemStatus;
  tariffId: number | null;
  code: string;
  name: string;
  category: string;
  rate: number | null;
  patientId: number;
  patientUhid: string;
  patientName: string;
  patientGender: string;
  patientAge: string | null;
  doctor: string | null;
  orderNo: string;
  orderedAt: string;
  orderedBy: string;
  billId: number | null;
  billNo: string | null;
  access: string;
  accessTone: BadgeTone;
  ready: boolean;
  completedAt: string | null;
  completedBy: string | null;
  notes: string | null;
}

export interface RequestOption {
  id: number;
  code: string;
  name: string;
  category: string;
  rate: number;
}

export interface ReconRow {
  category: string;
  requested: number;
  notBilled: number;
  billed: number;
  cleared: number;
  completed: number;
  pending: number;
  value: number;
}

export interface Reconciliation {
  from: string;
  to: string;
  rows: ReconRow[];
  unbilled: ServiceItem[];
}

export const SERVICES_KEY = ['services'] as const;

/** Price-list categories in the words the hospital uses (K08, D-056). */
export const CATEGORY_LABEL: Record<string, string> = {
  INVESTIGATION: 'Investigations (ECG)',
  PROCEDURE: 'Procedures (injection, dressing)',
  NURSING_SERVICE: 'Nursing services (nebulization)',
  OTHER: 'Other services',
  LAB: 'Lab tests',
};

export const categoryLabel = (c: string) => CATEGORY_LABEL[c] ?? c;

export const fetchWorklist = () => apiFetch<ServiceItem[]>('/api/v1/orders/service-worklist');

export const fetchAdvised = (patientId: number) =>
  apiFetch<ServiceItem[]>(
    `/api/v1/orders/advised?${new URLSearchParams({ patientId: String(patientId) }).toString()}`,
  );

export const searchRequestable = (q: string, signal?: AbortSignal) =>
  apiFetch<RequestOption[]>(
    `/api/v1/orders/requestable?${new URLSearchParams({ q }).toString()}`,
    signal ? { signal } : {},
  );

export interface AdvisingDoctor {
  id: number;
  name: string;
  department: string;
}

/** Active doctors from the master for the request's Doctor field (K20 C-8). */
export const fetchAdvisingDoctors = (signal?: AbortSignal) =>
  apiFetch<AdvisingDoctor[]>('/api/v1/orders/advising-doctors', signal ? { signal } : {});

export const requestServices = (body: {
  patientId: number;
  doctorId: number | null;
  lines: { tariffId: number; qty: number }[];
}) =>
  apiFetch<{ orderId: number; orderNo: string; items: number }>('/api/v1/orders/requests', {
    method: 'POST',
    body,
  });

export const completeService = (id: number, notes: string) =>
  apiFetch<ServiceItem>(`/api/v1/orders/items/${String(id)}/complete`, {
    method: 'POST',
    body: { notes },
  });

export const withdrawRequest = (id: number, reason: string) =>
  apiFetch<ServiceItem>(`/api/v1/orders/items/${String(id)}/withdraw`, {
    method: 'POST',
    body: { reason },
  });

export const fetchReconciliation = (from: string, to: string) =>
  apiFetch<Reconciliation>(
    `/api/v1/orders/reconciliation?${new URLSearchParams({ from, to }).toString()}`,
  );

export const ymd = (d: Date) =>
  `${String(d.getFullYear())}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
