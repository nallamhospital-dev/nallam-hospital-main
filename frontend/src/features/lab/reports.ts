import { apiFetch } from '@/shared/api/http';
import type { Flag, ResultVisit } from './results';

/** Lab Part 2, slice L2d (docs/modules/07-lab-part2.md §9): report, desk, hand-over, register. */
export const LAB_REPORTS_KEY = ['lab', 'reports'] as const;
export const LAB_REGISTER_KEY = ['lab', 'notifiables'] as const;

export interface ReportTest {
  orderItemId: number;
  name: string;
  department: string | null;
  sampleType: string | null;
  method: string | null;
  note: string | null;
  reportNo: string;
  rows: {
    name: string;
    value: string | null;
    unit: string | null;
    range: string;
    flag: Flag;
    amended: boolean;
  }[];
  calls: { toName: string; by: string | null; at: string }[];
  amendments: {
    no: number;
    reason: string;
    changes: { name: string; from: string; to: string }[];
    by: string | null;
    at: string;
    replaced: string;
  }[];
  testedBy: string | null;
  signer: string | null;
  signature: boolean;
  signedAt: string;
}

export interface LabReport {
  visitId: number;
  sid: string;
  /** Confidential and the reader is not lab staff: only the SID is sent (LR-26). */
  locked: boolean;
  superseded: boolean;
  confidential: boolean;
  copies: number;
  patientName: string | null;
  uhid: string | null;
  gender: string | null;
  ageText: string | null;
  pregnant: boolean | null;
  doctor: string | null;
  cameBy: 'DOCTOR' | 'OUTSIDE' | 'SELF' | null;
  collectedAt: string | null;
  receivedAt: string | null;
  reportedAt: string | null;
  establishmentRegNo: string | null;
  tests: ReportTest[];
  pending: string[];
}

export type DeskStatus = 'PARTIAL' | 'READY' | 'SENT' | 'HANDED_OVER';

export interface DeskLine {
  id: number;
  sid: string;
  patientName: string;
  uhid: string | null;
  mobile: string | null;
  doctor: string | null;
  tests: string;
  confidential: boolean;
  status: DeskStatus;
  uncollected: boolean;
  amendedSinceHandover: boolean;
  due: number;
  createdAt: string;
  readyAt: string | null;
  handedOverAt: string | null;
  handedToName: string | null;
}

export type HandTo = 'SELF' | 'ATTENDER' | 'DOCTOR_STAFF';

export interface HandOver {
  to: HandTo;
  name: string;
  counselled: boolean;
  authorised: boolean;
}

export interface NotifiableCase {
  orderItemId: number;
  visitId: number;
  sid: string;
  patientName: string;
  uhid: string | null;
  gender: string | null;
  mobile: string | null;
  test: string;
  result: string;
  program: 'TB' | 'IDSP';
  status: 'PENDING' | 'REPORTED';
  overdue: boolean;
  positiveAt: string;
  dueAt: string;
  portalRef: string | null;
  note: string | null;
  reportedBy: string | null;
  reportedAt: string | null;
}

export const PORTAL = { TB: 'Ni-kshay', IDSP: 'IHIP / IDSP' } as const;

const opt = (signal?: AbortSignal) => (signal ? { signal } : {});

export const fetchReport = (visitId: string, asOf: string | null, signal?: AbortSignal) =>
  apiFetch<LabReport>(
    `/api/v1/lab/reports/visits/${visitId}${asOf ? `?asOf=${encodeURIComponent(asOf)}` : ''}`,
    opt(signal),
  );

export const markPrinted = (visitId: number) =>
  apiFetch<undefined>(`/api/v1/lab/reports/visits/${visitId}/printed`, {
    method: 'POST',
    body: {},
  });

export const signatureUrl = (orderItemId: number) =>
  `/api/v1/lab/reports/orders/${orderItemId}/signature`;

export const fetchReportDesk = (signal?: AbortSignal) =>
  apiFetch<DeskLine[]>('/api/v1/lab/reports', opt(signal));

export const handOver = (visitId: number, body: HandOver) =>
  apiFetch<ResultVisit>(`/api/v1/lab/reports/visits/${visitId}/handover`, {
    method: 'POST',
    body,
  });

export const amendReport = (
  orderItemId: number,
  body: { version: number; values: Record<string, string>; reason: string },
) =>
  apiFetch<ResultVisit>(`/api/v1/lab/results/orders/${orderItemId}/amendments`, {
    method: 'POST',
    body,
  });

export type MessageKind = 'REPORT' | 'DOCTOR' | 'RECOLLECT';

export interface Message {
  kind: MessageKind;
  toName?: string;
  mobile?: string;
}

/** Checks and logs the message; the link opens it in WhatsApp, where staff press Send. */
export const sendWhatsapp = (visitId: number, body: Message) =>
  apiFetch<{ link: string; visit: ResultVisit }>(`/api/v1/lab/reports/visits/${visitId}/whatsapp`, {
    method: 'POST',
    body,
  });

export const fetchDoctorContact = (visitId: number, signal?: AbortSignal) =>
  apiFetch<{ name: string | null; mobile: string | null }>(
    `/api/v1/lab/reports/visits/${visitId}/doctor-contact`,
    opt(signal),
  );

export const fetchRegister = (signal?: AbortSignal) =>
  apiFetch<NotifiableCase[]>('/api/v1/lab/notifiables', opt(signal));

export const markReported = (orderItemId: number, body: { portalRef: string; note: string }) =>
  apiFetch<NotifiableCase[]>(`/api/v1/lab/notifiables/${orderItemId}/reported`, {
    method: 'POST',
    body,
  });
