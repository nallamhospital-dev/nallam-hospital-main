import { apiFetch } from '@/shared/api/http';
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
  requestedBy: 'PATIENT' | 'OUTSIDE' | 'DOCTOR';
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
  payments: BillPayment[];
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
  requestedBy: 'PATIENT' | 'OUTSIDE';
  outsideDoctor: string;
  lines: { tariffId: number; qty: number }[];
  discount: string;
  discountReason: string;
  payment: PaymentPart[] | null;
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

export const searchTariff = (q: string, signal?: AbortSignal) =>
  apiFetch<TariffOption[]>(
    `/api/v1/bills/tariff?${new URLSearchParams({ q }).toString()}`,
    signal ? { signal } : {},
  );

export const createBill = (b: NewBill) => {
  const body = {
    patientId: b.patientId,
    requestedBy: b.requestedBy,
    lines: b.lines,
    ...(b.requestedBy === 'OUTSIDE' ? { outsideDoctor: b.outsideDoctor } : {}),
    ...(Number(b.discount) > 0 ? { discount: b.discount, discountReason: b.discountReason } : {}),
    ...(b.payment ? { payment: b.payment } : {}),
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
