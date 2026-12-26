import { apiFetch } from '@/shared/api/http';
import type { LabPriority, LabVisit, Consent } from '@/features/lab/api';
import type { PaymentPart } from '@/features/payments/api';
import type { BadgeTone } from '@/shared/ui/Badge';

export type BillStatus =
  | 'UNPAID'
  | 'PARTIALLY_PAID'
  | 'PAID'
  | 'DISCOUNT_PENDING'
  | 'CANCEL_PENDING'
  | 'REFUND_DUE'
  | 'CANCELLED';

export type RequestedBy = 'PATIENT' | 'OUTSIDE' | 'DOCTOR';

export interface BillLine {
  lineNo: number;
  code: string;
  name: string;
  group: string;
  qty: number;
  rate: number;
  amount: number;
}

export interface BillPayment {
  receiptNo: string;
  kind: string;
  mode: string;
  amount: number;
  tendered: number | null;
  changeGiven: number | null;
  reference: string | null;
  at: string;
  by: string;
}

export interface Bill {
  id: number;
  billNo: string;
  kind: string;
  patient: { id: number; uhid: string; name: string; gender: string; age: string; mobile: string };
  requestedBy: RequestedBy;
  doctor: string | null;
  outsideDoctor: string | null;
  lines: BillLine[];
  gross: number;
  discount: number;
  discountReason: string | null;
  net: number;
  roundOff: number;
  payable: number;
  paid: number;
  refunded: number;
  balance: number;
  status: BillStatus;
  cancelReason: string | null;
  creditType: 'CREDIT' | 'EMERGENCY' | null;
  creditReason: string | null;
  creditStatus: 'PENDING' | 'APPROVED' | 'REJECTED' | 'EMERGENCY' | null;
  payments: BillPayment[];
  lab: LabVisit | null;
  createdAt: string;
  createdBy: string;
  businessDate: string;
  version: number;
}

export interface BillRow {
  id: number;
  billNo: string;
  kind: string;
  patientUhid: string;
  patientName: string;
  patientMobile: string;
  payable: number;
  paid: number;
  balance: number;
  status: BillStatus;
  createdAt: string;
  createdBy: string;
}

export interface BillPage {
  rows: BillRow[];
  total: number;
  page: number;
  size: number;
}

export interface TariffOption {
  id: number;
  code: string;
  name: string;
  group: string;
  rate: number;
}

export interface NewBill {
  patientId: number;
  requestedBy: RequestedBy;
  outsideDoctor: string;
  doctorId: number | null;
  lines: { tariffId: number; qty: number; requestItems?: number[] }[];
  payment: PaymentPart[] | null;
  lab: {
    priority: LabPriority;
    clinicalNotes: string | null;
    prescriptionFileId: number | null;
    consent: Consent | null;
    pregnant: boolean | null;
  } | null;
}

/** What the counter must know about a lab test on the bill. */
export interface LabTestOnBill {
  tariffId: number;
  sampleType: string;
  tatHours: number;
  rxRequired: boolean;
  consentRequired: boolean;
  pregnancyRange: boolean;
}

export interface DoctorOption {
  id: number;
  name: string;
  department: string;
}

export const BILLS_KEY = ['bills'] as const;
export const billKey = (id: string | number) => ['bills', 'one', String(id)] as const;

export const STATUS_LABEL: Record<BillStatus, string> = {
  UNPAID: 'Unpaid',
  PARTIALLY_PAID: 'Part paid',
  PAID: 'Paid',
  DISCOUNT_PENDING: 'Discount pending',
  CANCEL_PENDING: 'Cancel pending',
  REFUND_DUE: 'Refund due',
  CANCELLED: 'Cancelled',
};

export const STATUS_TONE: Record<BillStatus, BadgeTone> = {
  UNPAID: 'warning',
  PARTIALLY_PAID: 'warning',
  PAID: 'success',
  DISCOUNT_PENDING: 'purple',
  CANCEL_PENDING: 'purple',
  REFUND_DUE: 'danger',
  CANCELLED: 'muted',
};

export interface PatientBills {
  count: number;
  billed: number;
  balance: number;
  latest: BillRow[];
}

export const fetchPatientBills = (patientId: number) =>
  apiFetch<PatientBills>(`/api/v1/bills/by-patient/${String(patientId)}`);

export const searchTariff = (q: string, signal?: AbortSignal) =>
  apiFetch<TariffOption[]>(
    `/api/v1/bills/tariff?${new URLSearchParams({ q }).toString()}`,
    signal ? { signal } : {},
  );

export const fetchLabTestsOf = (tariffIds: number[]) =>
  apiFetch<LabTestOnBill[]>(`/api/v1/bills/lab-tests?tariffIds=${tariffIds.join(',')}`);

export const fetchBillDoctors = () => apiFetch<DoctorOption[]>('/api/v1/bills/doctors');

export const createBill = (b: NewBill) => {
  const body = {
    patientId: b.patientId,
    requestedBy: b.requestedBy,
    lines: b.lines,
    ...(b.requestedBy === 'OUTSIDE' ? { outsideDoctor: b.outsideDoctor } : {}),
    ...(b.requestedBy === 'DOCTOR' ? { doctorId: b.doctorId } : {}),
    ...(b.payment ? { payment: b.payment } : {}),
    ...(b.lab ? { lab: b.lab } : {}),
  };
  return apiFetch<Bill>('/api/v1/bills', { method: 'POST', body });
};

export const fetchBill = (id: string) => apiFetch<Bill>(`/api/v1/bills/${encodeURIComponent(id)}`);

export const fetchRegister = (params: {
  from: string;
  to: string;
  q: string;
  status: string;
  page: number;
}) => {
  const p = new URLSearchParams({ from: params.from, to: params.to, page: String(params.page) });
  if (params.q.trim()) p.set('q', params.q.trim());
  if (params.status) p.set('status', params.status);
  return apiFetch<BillPage>(`/api/v1/bills?${p.toString()}`);
};

export const payBill = (id: number, payment: PaymentPart[]) =>
  apiFetch<Bill>(`/api/v1/bills/${String(id)}/payments`, { method: 'POST', body: { payment } });

export const cancelBill = (id: number, version: number, reason: string) =>
  apiFetch<Bill>(`/api/v1/bills/${String(id)}/cancel`, {
    method: 'POST',
    body: { version, reason },
  });

export const refundBill = (id: number, payment: PaymentPart[]) =>
  apiFetch<Bill>(`/api/v1/bills/${String(id)}/refund`, { method: 'POST', body: { payment } });

/** Lines in the order their groups first appear, as the printout shows them. */
export function groupLines(lines: BillLine[]): { name: string; lines: BillLine[] }[] {
  const out: { name: string; lines: BillLine[] }[] = [];
  for (const l of lines) {
    let g = out.find((x) => x.name === l.group);
    if (!g) {
      g = { name: l.group, lines: [] };
      out.push(g);
    }
    g.lines.push(l);
  }
  return out;
}

export const fetchDesk = () => apiFetch<BillRow[]>('/api/v1/bills/desk');

export const markCredit = (id: number, type: 'CREDIT' | 'EMERGENCY', reason: string) =>
  apiFetch<Bill>(`/api/v1/bills/${String(id)}/credit`, { method: 'POST', body: { type, reason } });

export interface Amounts {
  in: number;
  out: number;
  net: number;
  receipts: number;
}

export interface ReportLine {
  key: string;
  label: string;
  amounts: Amounts;
}

export interface CollectionsReport {
  from: string;
  to: string;
  everyone: boolean;
  total: Amounts;
  byMode: ReportLine[];
  byCounter: ReportLine[];
  bySource: ReportLine[];
  byCashier: ReportLine[];
  byDay: { day: string; total: Amounts; byMode: ReportLine[] }[];
  bills: {
    bills: number;
    gross: number;
    discount: number;
    payable: number;
    paid: number;
    outstanding: number;
    cancelled: number;
    onCredit: number;
  };
}

export const fetchCollections = (from: string, to: string) =>
  apiFetch<CollectionsReport>(
    `/api/v1/reports/collections?${new URLSearchParams({ from, to }).toString()}`,
  );
