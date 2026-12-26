import type { PaymentPart } from '@/features/payments/api';
import { apiFetch } from '@/shared/api/http';
import type { BadgeTone } from '@/shared/ui/Badge';

export type SaleStatus =
  'UNPAID' | 'PARTIALLY_PAID' | 'PAID' | 'CANCEL_PENDING' | 'REFUND_DUE' | 'CANCELLED';

export interface ShelfBatch {
  batchId: number;
  batchNo: string;
  expiryDate: string;
  mrp: number;
  qty: number;
  expiringSoon: boolean;
}

export interface ShelfItem {
  itemId: number;
  code: string;
  name: string;
  unit: string;
  gstPct: number;
  available: number;
  batches: ShelfBatch[];
}

export interface RxItem {
  orderItemId: number;
  itemId: number;
  itemName: string;
  qty: number;
  dosage: string;
  available: number;
}

export interface Prescription {
  orderId: number;
  orderNo: string;
  orderedAt: string;
  doctorId: number | null;
  doctorName: string | null;
  items: RxItem[];
}

export interface SaleLine {
  id: number;
  lineNo: number;
  itemId: number;
  itemName: string;
  batchNo: string;
  expiryDate: string;
  qty: number;
  mrp: number;
  gstPct: number;
  amount: number;
  taxable: number;
  gst: number;
  returnedQty: number;
}

export interface ReturnView {
  id: number;
  returnNo: string;
  status: 'PENDING' | 'APPROVED' | 'REJECTED';
  reason: string | null;
  amount: number;
  decisionNote: string | null;
  createdAt: string;
}

export interface Sale {
  id: number;
  billNo: string;
  channel: 'PRESCRIPTION' | 'COUNTER';
  patientId: number | null;
  uhid: string | null;
  customerName: string;
  customerPhone: string | null;
  doctorName: string | null;
  receiptNo: string | null;
  gross: number;
  roundOff: number;
  total: number;
  taxable: number;
  gst: number;
  paid: number;
  refunded: number;
  refundDue: number;
  due: number;
  status: SaleStatus;
  cancelReason: string | null;
  createdAt: string;
  createdByName: string;
  businessDate: string;
  version: number;
  lines: SaleLine[];
  returns: ReturnView[];
}

export interface SaleRow {
  id: number;
  billNo: string;
  channel: string;
  customer: string;
  total: number;
  paid: number;
  refunded: number;
  status: SaleStatus;
  createdAt: string;
}

export interface PatientSales {
  count: number;
  billed: number;
  balance: number;
  latest: SaleRow[];
}

export interface SalePage {
  rows: SaleRow[];
  total: number;
  page: number;
  size: number;
}

export interface CountLine {
  itemId: number;
  itemName: string;
  expected: number;
  counted: number;
  difference: number;
  value: number;
  remark: string | null;
}

export interface Count {
  date: string;
  id: number | null;
  status: 'OPEN' | 'CLOSED' | 'SUBMITTED' | 'REVIEWED';
  shortageValue: number | null;
  countedBy: string | null;
  reviewNote: string | null;
  toCount: { itemId: number; itemName: string; unit: string }[];
  lines: CountLine[];
}

export interface InsightDay {
  day: string;
  bills: number;
  sales: number;
  cost: number;
  margin: number;
  registered: number;
  walkIn: number;
}

export interface Insights {
  from: string;
  to: string;
  sales: number;
  cost: number;
  margin: number;
  registered: number;
  walkIn: number;
  bills: number;
  days: InsightDay[];
  topItems: { itemName: string; qty: number; sales: number; cost: number; margin: number }[];
}

export interface SaleInput {
  patientId?: number;
  customerName?: string;
  customerPhone?: string;
  lines: { itemId: number; batchId?: number; qty: number; orderItemId?: number }[];
  payment: PaymentPart[];
}

export const PHARMACY_KEY = ['pharmacy'] as const;
export const saleKey = (id: number | string) => ['pharmacy', 'sale', String(id)] as const;

export const searchShelf = (q: string, signal?: AbortSignal) =>
  apiFetch<ShelfItem[]>(
    `/api/v1/pharmacy/shelf?q=${encodeURIComponent(q)}`,
    signal ? { signal } : {},
  );

export const fetchShelfItems = (ids: number[]) =>
  apiFetch<ShelfItem[]>(`/api/v1/pharmacy/shelf/items?ids=${ids.join(',')}`);

export const fetchPatientSales = (patientId: number) =>
  apiFetch<PatientSales>(`/api/v1/pharmacy/patients/${String(patientId)}/sales`);

export const scanCode = (code: string) =>
  apiFetch<{ item: ShelfItem; batchId: number | null } | null>(
    `/api/v1/pharmacy/scan?code=${encodeURIComponent(code)}`,
  );

export const fetchPrescriptions = (patientId: number, signal?: AbortSignal) =>
  apiFetch<Prescription[]>(
    `/api/v1/pharmacy/prescriptions?patientId=${String(patientId)}`,
    signal ? { signal } : {},
  );

export const createSale = (body: SaleInput) =>
  apiFetch<Sale>('/api/v1/pharmacy/sales', { method: 'POST', body });

export const fetchSales = (p: {
  from: string;
  to: string;
  q: string;
  status: string;
  page: number;
}) => {
  const s = new URLSearchParams({ from: p.from, to: p.to, page: String(p.page), size: '25' });
  if (p.q.trim()) s.set('q', p.q.trim());
  if (p.status) s.set('status', p.status);
  return apiFetch<SalePage>(`/api/v1/pharmacy/sales?${s.toString()}`);
};

export const fetchSale = (id: number | string, signal?: AbortSignal) =>
  apiFetch<Sale>(`/api/v1/pharmacy/sales/${String(id)}`, signal ? { signal } : {});

export const collectSale = (id: number, payment: PaymentPart[]) =>
  apiFetch<Sale>(`/api/v1/pharmacy/sales/${String(id)}/payments`, {
    method: 'POST',
    body: { payment },
  });

export const requestReturn = (
  id: number,
  reason: string,
  lines: { saleLineId: number; qty: number; disposition: string }[],
) =>
  apiFetch<Sale>(`/api/v1/pharmacy/sales/${String(id)}/returns`, {
    method: 'POST',
    body: { reason, lines },
  });

export const requestCancel = (id: number, version: number, reason: string) =>
  apiFetch<Sale>(`/api/v1/pharmacy/sales/${String(id)}/cancel`, {
    method: 'POST',
    body: { version, reason },
  });

export const payRefund = (id: number, payment: PaymentPart) =>
  apiFetch<Sale>(`/api/v1/pharmacy/sales/${String(id)}/refund`, {
    method: 'POST',
    body: { payment },
  });

export const fetchRefundsDue = (signal?: AbortSignal) =>
  apiFetch<SaleRow[]>('/api/v1/pharmacy/refunds-due', signal ? { signal } : {});

export const fetchReceiptProfile = () =>
  apiFetch<{ gstin: string; drugLicence: string; note: string }>(
    '/api/v1/pharmacy/receipt-profile',
  );

export const fetchCount = (signal?: AbortSignal) =>
  apiFetch<Count>('/api/v1/pharmacy/count', signal ? { signal } : {});

export const submitCount = (lines: { itemId: number; counted: number; remark: string }[]) =>
  apiFetch<Count>('/api/v1/pharmacy/count', { method: 'POST', body: { lines } });

export const fetchWaitingCounts = (signal?: AbortSignal) =>
  apiFetch<Count[]>('/api/v1/pharmacy/counts/waiting', signal ? { signal } : {});

export const reviewCount = (id: number, note: string) =>
  apiFetch<Count>(`/api/v1/pharmacy/counts/${String(id)}/review`, {
    method: 'POST',
    body: { note },
  });

export const fetchInsights = (from: string, to: string, signal?: AbortSignal) =>
  apiFetch<Insights>(`/api/v1/pharmacy/insights?from=${from}&to=${to}`, signal ? { signal } : {});

export const STATUS_LABEL: Record<SaleStatus, string> = {
  UNPAID: 'Unpaid',
  PARTIALLY_PAID: 'Part paid',
  PAID: 'Paid',
  CANCEL_PENDING: 'Cancel pending',
  REFUND_DUE: 'Refund due',
  CANCELLED: 'Cancelled',
};

export const STATUS_TONE: Record<SaleStatus, BadgeTone> = {
  UNPAID: 'danger',
  PARTIALLY_PAID: 'warning',
  PAID: 'success',
  CANCEL_PENDING: 'purple',
  REFUND_DUE: 'warning',
  CANCELLED: 'muted',
};

export const DISPOSITIONS = [
  ['RESTOCK', 'Back to shelf'],
  ['QUARANTINE', 'Keep aside (damaged)'],
  ['WRITE_OFF', 'Write off'],
] as const;

export const ymd = (d: Date) =>
  `${String(d.getFullYear())}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
