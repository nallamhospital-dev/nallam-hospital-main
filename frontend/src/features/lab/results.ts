import { apiFetch } from '@/shared/api/http';

/** Lab Part 2, slice L2b (docs/modules/07-lab-part2.md §9): receive, reject and results. */
export const LAB_RESULTS_KEY = ['lab', 'results'] as const;

export type Flag = '' | 'L' | 'H' | 'LL' | 'HH' | 'A';
export type TestStatus = 'READY' | 'SAMPLE_COLLECTED' | 'RESULTED' | 'COMPLETED' | 'CANCELLED';

export interface ResultRow {
  name: string;
  kind: 'NUM' | 'TEXT';
  unit: string | null;
  low: number | null;
  high: number | null;
  critLow: number | null;
  critHigh: number | null;
  range: string;
  expected: string | null;
  value: string | null;
  flag: Flag;
  previous: string | null;
}

export interface Correction {
  name: string;
  from: string;
  to: string;
  reason: string;
  at: string;
  by: number;
}

export interface ResultTest {
  orderItemId: number;
  code: string | null;
  name: string;
  tubeCode: string;
  /** Confidential and the reader is not lab staff: values are left out (LR-26). */
  hidden: boolean;
  collected: boolean;
  received: boolean;
  status: TestStatus;
  rows: ResultRow[];
  enteredBy: number | null;
  enteredAt: string | null;
  critical: boolean;
  version: number;
  corrections: Correction[];
}

export interface ResultVisit {
  id: number;
  sid: string;
  patientId: number;
  patientName: string;
  uhid: string | null;
  gender: string | null;
  ageText: string | null;
  pregnant: boolean | null;
  tests: ResultTest[];
}

/** The demo's flag words (lab/sid.js FLAG). */
export const FLAG_TEXT: Record<Exclude<Flag, ''>, { label: string; cls: string }> = {
  H: { label: 'High', cls: 'hi' },
  L: { label: 'Low', cls: 'lo' },
  HH: { label: 'Critical high', cls: 'crit' },
  LL: { label: 'Critical low', cls: 'crit' },
  A: { label: 'Abnormal', cls: 'abn' },
};

export const STATE_TEXT: Record<TestStatus, { label: string; tone: string }> = {
  READY: { label: 'Waiting for sample', tone: 'info' },
  SAMPLE_COLLECTED: { label: 'Results to enter', tone: 'purple' },
  RESULTED: { label: 'Waiting for verification', tone: 'warning' },
  COMPLETED: { label: 'Verified', tone: 'success' },
  CANCELLED: { label: 'Cancelled', tone: '' },
};

export const fetchResultVisit = (id: number, signal?: AbortSignal) =>
  apiFetch<ResultVisit>(`/api/v1/lab/results/visits/${id}`, signal ? { signal } : {});

export const receiveTube = (code: string) =>
  apiFetch<ResultVisit>('/api/v1/lab/samples/receive', { method: 'POST', body: { code } });

export const rejectTube = (code: string, reason: string) =>
  apiFetch<ResultVisit>('/api/v1/lab/samples/reject', {
    method: 'POST',
    body: { code, reason },
  });

export const saveResults = (
  orderItemId: number,
  body: { version: number; values: Record<string, string>; reason?: string },
) => apiFetch<ResultVisit>(`/api/v1/lab/results/orders/${orderItemId}`, { method: 'PUT', body });

export const setPregnancy = (visitId: number, pregnant: boolean | null) =>
  apiFetch<ResultVisit>(`/api/v1/lab/results/visits/${visitId}/pregnancy`, {
    method: 'PUT',
    body: { pregnant },
  });

/** As the server reads it: commas only as thousands separators, so "6,5" is not a number. */
const NUMBER = /^-?(\d{1,10}|\d{1,3}(,\d{2,3})*,\d{3})(\.\d{1,4})?$/;

/** The flag a value would get, shown live while typing (the server decides on save). */
export function liveFlag(row: ResultRow, value: string): Flag {
  const v = value.trim();
  if (!v) return '';
  if (row.kind === 'TEXT') {
    return !row.expected || row.expected.trim().toLowerCase() === v.toLowerCase() ? '' : 'A';
  }
  if (!NUMBER.test(v)) return '';
  const n = Number(v.replace(/,/g, ''));
  if (row.critLow !== null && n < row.critLow) return 'LL';
  if (row.critHigh !== null && n > row.critHigh) return 'HH';
  if (row.low !== null && n < row.low) return 'L';
  if (row.high !== null && n > row.high) return 'H';
  return '';
}
