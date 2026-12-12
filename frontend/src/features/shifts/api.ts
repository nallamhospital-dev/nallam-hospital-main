import { apiFetch } from '@/shared/api/http';
import { formatDateTime } from '@/shared/lib/format';

export type Counter = 'MAIN' | 'PHARMACY';
export type ShiftStatus = 'OPEN' | 'HANDOVER_PENDING' | 'HANDED_OVER' | 'CLOSED' | 'VERIFIED';
export type PaymentMode = 'CASH' | 'UPI' | 'CARD' | 'OTHER';
/** Note value → how many; JSON keys arrive as strings. */
export type Count = Record<string, number>;

export interface ShiftRow {
  id: number;
  shiftNo: string;
  userId: number;
  userName: string;
  counter: Counter;
  slotName: string;
  businessDate: string;
  startedAt: string;
  closedAt: string | null;
  openingFloat: number;
  expectedCash: number | null;
  countedCash: number | null;
  difference: number | null;
  handoverToId: number | null;
  handoverToName: string | null;
  handoverAmount: number | null;
  handoverAcceptedAt: string | null;
  status: ShiftStatus;
  verifiedByName: string | null;
  version: number;
}

export interface ModeTotal {
  mode: PaymentMode;
  in: number;
  out: number;
  net: number;
}

export interface ShiftSummary {
  byMode: ModeTotal[];
  collected: number;
  refunded: number;
  online: number;
  expectedCash: number;
  payments: number;
  refunds: number;
}

export interface ShiftTransaction {
  at: string;
  receiptNo: string;
  source: string;
  kind: string;
  mode: PaymentMode;
  amount: number;
  reference: string | null;
  userName: string;
}

export interface ShiftReport {
  shift: ShiftRow;
  closeNote: string | null;
  handoverNote: string | null;
  openingCount: Count;
  closingCount: Count;
  summary: ShiftSummary;
  transactions: ShiftTransaction[];
  canVerify: boolean;
}

export interface ShiftSetup {
  slots: { name: string; startHour: number; endHour: number }[];
  currentSlot: string;
  denominations: number[];
  defaultFloat: number;
  tolerance: number;
  suggestedFloat: number;
  suggestedFrom: string | null;
  handoverTo: { id: number; name: string }[];
}

export interface CurrentShift {
  shift: ShiftReport | null;
  pendingHandover: { shift: ShiftRow; count: Count } | null;
  setup: ShiftSetup;
}

export interface ShiftRegister {
  rows: ShiftRow[];
  open: number;
  handoverPending: number;
  shortLastWeek: number;
  shortShiftsLastWeek: number;
  outsideCount: number;
  outsideAmount: number;
}

export const SHIFTS_KEY = ['shifts'] as const;

export const COUNTER_LABEL: Record<Counter, string> = {
  MAIN: 'Main Counter',
  PHARMACY: 'Pharmacy Counter',
};

export const SHIFT_LABEL: Record<ShiftStatus, string> = {
  OPEN: 'In progress',
  HANDOVER_PENDING: 'Handover pending',
  HANDED_OVER: 'Handed over',
  CLOSED: 'Closed',
  VERIFIED: 'Verified',
};

export const fetchCurrent = () => apiFetch<CurrentShift>('/api/v1/shifts/current');
export const fetchMine = () => apiFetch<ShiftRow[]>('/api/v1/shifts/mine');
export const fetchReport = (id: string) =>
  apiFetch<ShiftReport>(`/api/v1/shifts/${encodeURIComponent(id)}`);
export const fetchRegister = (from: string, to: string) =>
  apiFetch<ShiftRegister>(`/api/v1/shifts?${new URLSearchParams({ from, to }).toString()}`);

export const startShift = (slotName: string, count: Count) =>
  apiFetch<ShiftReport>('/api/v1/shifts', { method: 'POST', body: { slotName, count } });

export const closeShift = (
  id: number,
  body: { version: number; count: Count; handoverTo: number | null; note: string },
) => apiFetch<ShiftReport>(`/api/v1/shifts/${String(id)}/close`, { method: 'POST', body });

export const answerHandover = (id: number, accept: boolean, note: string) =>
  apiFetch<ShiftReport>(`/api/v1/shifts/${String(id)}/handover/${accept ? 'accept' : 'reject'}`, {
    method: 'POST',
    body: { note },
  });

export const verifyShift = (id: number) =>
  apiFetch<ShiftReport>(`/api/v1/shifts/${String(id)}/verify`, { method: 'POST' });

/** The clock time of a date-time, as the demo shows it in shift lists. */
export const timeOf = (at: string) => formatDateTime(at).split(', ')[1] ?? '';

/** Sum of note × count, in whole rupees. */
export function countTotal(count: Count): number {
  return Object.entries(count).reduce((t, [note, n]) => t + Number(note) * n, 0);
}

/** The demo's toDenoms(): an amount broken into the largest notes first. */
export function toCount(amount: number, notes: readonly number[]): Count {
  const out: Count = {};
  let left = Math.round(amount);
  for (const d of notes) {
    const n = Math.floor(left / d);
    if (n) {
      out[String(d)] = n;
      left -= n * d;
    }
  }
  return out;
}
