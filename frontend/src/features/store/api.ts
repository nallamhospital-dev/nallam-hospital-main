import { apiFetch, apiUpload } from '@/shared/api/http';
import type { BadgeTone } from '@/shared/ui/Badge';

export interface Option {
  id: number;
  code: string | null;
  name: string;
  type: string;
  unit: string;
}

export interface GrnLine {
  lineNo: number;
  itemId: number;
  itemName: string;
  unit: string;
  batchNo: string;
  mfgDate: string | null;
  expiryDate: string | null;
  invoiceQty: number;
  receivedQty: number;
  rate: number;
  mrp: number | null;
  gstPct: number;
  amount: number;
}

export type GrnStatus = 'PENDING_APPROVAL' | 'POSTED' | 'REJECTED';

export interface Grn {
  id: number;
  grnNo: string;
  supplier: string;
  invoiceNo: string;
  invoiceDate: string;
  docsNote: string | null;
  subtotal: number;
  tax: number;
  total: number;
  exceptions: string | null;
  status: GrnStatus;
  createdAt: string;
  createdBy: string;
  postedAt: string | null;
  lines: GrnLine[];
}

export interface GrnRow {
  id: number;
  grnNo: string;
  supplier: string;
  invoiceNo: string;
  invoiceDate: string;
  total: number;
  status: GrnStatus;
  exceptions: string | null;
  createdAt: string;
  createdBy: string;
}

export interface NewGrnLine {
  itemId: number;
  batchNo: string;
  mfgDate: string | null;
  expiryDate: string | null;
  invoiceQty: string;
  receivedQty: string;
  rate: string;
  mrp: string | null;
}

export interface BatchRow {
  batchId: number;
  batchNo: string;
  expiryDate: string | null;
  mrp: number | null;
  rate: number | null;
  qty: number;
  quarantined: boolean;
}

export interface ShelfItem {
  itemId: number;
  code: string | null;
  name: string;
  type: 'MEDICINE' | 'CONSUMABLE' | 'GENERAL' | 'LAB';
  unit: string;
  qty: number;
  reorderLevel: number;
  nearestExpiry: string | null;
  low: boolean;
  out: boolean;
  expiring: boolean;
  expired: boolean;
  batches: BatchRow[];
}

export interface Shelf {
  place: string;
  items: ShelfItem[];
}

export interface RefillSuggestion {
  itemId: number;
  name: string;
  unit: string;
  pharmacyQty: number;
  reorderLevel: number;
  storeQty: number;
}

export interface TransferRow {
  id: number;
  transferNo: string;
  from: string;
  to: string;
  note: string | null;
  at: string;
  by: string;
  lines: { itemName: string; batchNo: string; qty: number }[];
}

export interface AdjustmentRow {
  id: number;
  adjNo: string;
  place: string;
  itemName: string;
  batchNo: string;
  systemQty: number;
  physicalQty: number;
  reason: string;
  description: string;
  highValue: boolean;
  status: 'PENDING' | 'APPROVED' | 'REJECTED';
  requestedAt: string;
  requestedBy: string;
}

export interface HistoryRow {
  id: number;
  at: string;
  itemName: string;
  batchNo: string;
  place: string;
  type: string;
  qtyIn: number;
  qtyOut: number;
  balanceAfter: number;
  ref: string | null;
  by: string;
}

export interface HistoryPage {
  rows: HistoryRow[];
  total: number;
  page: number;
  size: number;
}

export const STORE_KEY = ['store'] as const;

export const ymd = (d: Date) =>
  `${String(d.getFullYear())}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

export const searchItems = (q: string, signal?: AbortSignal) =>
  apiFetch<Option[]>(
    `/api/v1/store/items?${new URLSearchParams({ q }).toString()}`,
    signal ? { signal } : {},
  );
export const fetchSuppliers = () => apiFetch<Option[]>('/api/v1/store/suppliers');
export const receiveGrn = (body: {
  supplierId: number;
  invoiceNo: string;
  invoiceDate: string;
  docsNote: string;
  lines: NewGrnLine[];
}) => apiFetch<Grn>('/api/v1/store/grns', { method: 'POST', body });
export const fetchGrns = (from: string, to: string) =>
  apiFetch<GrnRow[]>(`/api/v1/store/grns?${new URLSearchParams({ from, to }).toString()}`);
export const fetchGrn = (id: string) =>
  apiFetch<Grn>(`/api/v1/store/grns/${encodeURIComponent(id)}`);
export const fetchShelf = (place: 'CENTRAL_STORE' | 'PHARMACY') =>
  apiFetch<Shelf>(`/api/v1/store/shelf/${place}`);
export const fetchSuggestions = () =>
  apiFetch<RefillSuggestion[]>('/api/v1/store/transfers/suggestions');
export const sendToPharmacy = (lines: { batchId: number; qty: number }[], note: string) =>
  apiFetch<TransferRow>('/api/v1/store/transfers', { method: 'POST', body: { lines, note } });
export const fetchTransfers = (from: string, to: string) =>
  apiFetch<TransferRow[]>(
    `/api/v1/store/transfers?${new URLSearchParams({ from, to }).toString()}`,
  );
export const raiseCorrection = (body: {
  place: string;
  batchId: number;
  physicalQty: number;
  reason: string;
  description: string;
}) => apiFetch<AdjustmentRow>('/api/v1/store/corrections', { method: 'POST', body });
export const fetchCorrections = () => apiFetch<AdjustmentRow[]>('/api/v1/store/corrections');
export const fetchHistory = (p: {
  from: string;
  to: string;
  place: string;
  type: string;
  page: number;
}) => {
  const q = new URLSearchParams({ from: p.from, to: p.to, page: String(p.page) });
  if (p.place) q.set('place', p.place);
  if (p.type) q.set('type', p.type);
  return apiFetch<HistoryPage>(`/api/v1/store/history?${q.toString()}`);
};

export const TYPE_LABEL: Record<string, string> = {
  MEDICINE: 'Medicines',
  CONSUMABLE: 'Consumables',
  GENERAL: 'General items',
  LAB: 'Lab items',
};

export const MOVE_LABEL: Record<string, string> = {
  GRN: 'From supplier',
  TRANSFER_OUT: 'Sent out',
  TRANSFER_IN: 'Received',
  SALE: 'Sale',
  RETURN: 'Return',
  IP_ISSUE: 'IP issue',
  IP_RETURN: 'IP return',
  LAB_USE: 'Lab use',
  ADJUSTMENT: 'Correction',
  EXPIRY: 'Expired write-off',
};

export const REASONS: [string, string][] = [
  ['COUNT_MISMATCH', 'Count mismatch'],
  ['DAMAGED', 'Damaged'],
  ['LOST', 'Lost / missing'],
  ['FOUND', 'Found extra'],
  ['EXPIRED_FOUND', 'Expired found on shelf'],
  ['ENTRY_ERROR', 'Entry error'],
  ['OTHER', 'Other'],
];

export const problem = (e: unknown) =>
  e instanceof Error ? e.message : e ? 'The server could not be reached. Try again.' : null;

export const GRN_TONE: Record<GrnStatus, BadgeTone> = {
  POSTED: 'success',
  PENDING_APPROVAL: 'warning',
  REJECTED: 'danger',
};
export const GRN_LABEL: Record<GrnStatus, string> = {
  POSTED: 'Posted',
  PENDING_APPROVAL: 'Waiting for owner',
  REJECTED: 'Rejected',
};

export interface Place {
  id: number;
  code: string;
  name: string;
}

export type RequestStatus =
  'REQUESTED' | 'ISSUED' | 'RECEIVED' | 'SHORT' | 'RESOLVED' | 'REJECTED' | 'CANCELLED';

export interface StockRequest {
  id: number;
  requestNo: string;
  place: string;
  placeCode: string;
  status: RequestStatus;
  note: string | null;
  answer: string | null;
  receiverName: string | null;
  requestedAt: string;
  requestedBy: string;
  issuedAt: string | null;
  issuedBy: string | null;
  receivedAt: string | null;
  mine: boolean;
  lines: { itemId: number; itemName: string; unit: string; askedQty: number }[];
  issued: {
    batchId: number;
    itemName: string;
    batchNo: string;
    issuedQty: number;
    receivedQty: number | null;
  }[];
}

export const REQUEST_LABEL: Record<RequestStatus, string> = {
  REQUESTED: 'Asked',
  ISSUED: 'On the way',
  RECEIVED: 'Received',
  SHORT: 'Received short',
  RESOLVED: 'Short resolved',
  REJECTED: 'Refused',
  CANCELLED: 'Cancelled',
};

export const REQUEST_TONE: Record<RequestStatus, BadgeTone> = {
  REQUESTED: 'info',
  ISSUED: 'warning',
  RECEIVED: 'success',
  SHORT: 'danger',
  RESOLVED: 'neutral',
  REJECTED: 'muted',
  CANCELLED: 'muted',
};

const post = <T>(path: string, body?: unknown) =>
  apiFetch<T>(
    `/api/v1/store${path}`,
    body === undefined ? { method: 'POST' } : { method: 'POST', body },
  );

export const fetchMyPlaces = () => apiFetch<Place[]>('/api/v1/store/my-places');
export const fetchMyRequests = () => apiFetch<StockRequest[]>('/api/v1/store/requests');
export const fetchInbox = () => apiFetch<StockRequest[]>('/api/v1/store/requests/inbox');
export const askStore = (place: string, lines: { itemId: number; qty: number }[], note: string) =>
  post<StockRequest>('/requests', { place, lines, note });
export const cancelRequest = (id: number) => post<StockRequest>(`/requests/${String(id)}/cancel`);
export const issueRequest = (
  id: number,
  lines: { itemId: number; qty: number }[],
  note: string,
  receiver: string,
) => post<StockRequest>(`/requests/${String(id)}/issue`, { lines, note, receiver });
export const refuseRequest = (id: number, note: string) =>
  post<StockRequest>(`/requests/${String(id)}/refuse`, { note });
export const receiveRequest = (id: number, lines: { batchId: number; qty: number }[]) =>
  post<StockRequest>(`/requests/${String(id)}/receive`, { lines });
export const resolveShort = (id: number, found: boolean, note: string) =>
  post<StockRequest>(`/requests/${String(id)}/resolve`, { found, note });
export const fetchPlaceShelf = (place: string) =>
  apiFetch<Shelf>(`/api/v1/store/places/${place}/shelf`);
export const recordPlaceUse = (
  place: string,
  body: { batchId: number; qty: number; kind: string; note: string },
) => post<Shelf>(`/places/${place}/use`, body);
export const returnPlaceStock = (
  place: string,
  body: { batchId: number; qty: number; note: string },
) => post<Shelf>(`/places/${place}/return`, body);
export const batchAction = (
  batchId: number,
  action: 'quarantine' | 'release' | 'write-off' | 'supplier-return',
  body?: { reason?: string; qty?: number },
) => post<Shelf>(`/batches/${String(batchId)}/${action}`, body);

export interface GrnDraft {
  id: number;
  title: string;
  payload: string;
  updatedAt: string;
}

export interface GrnDoc {
  fileId: number;
  kind: 'INVOICE' | 'PHOTO';
  name: string;
  uploadedAt: string;
  by: string;
}

export interface Insights {
  stockValue: number;
  byType: { key: string; value: number; batches: number }[];
  expiringValue: number;
  expiredValue: number;
  fastMoving: { itemId: number; name: string; unit: string; out30: number; inStore: number }[];
  notMoving: { itemId: number; name: string; unit: string; out30: number; inStore: number }[];
}

export const fetchDrafts = () => apiFetch<GrnDraft[]>('/api/v1/store/grn-drafts');
export const saveDraft = (id: number | null, title: string, payload: string) =>
  id == null
    ? apiFetch<GrnDraft>('/api/v1/store/grn-drafts', { method: 'POST', body: { title, payload } })
    : apiFetch<GrnDraft>(`/api/v1/store/grn-drafts/${String(id)}`, {
        method: 'PUT',
        body: { title, payload },
      });
export const discardDraft = (id: number) =>
  apiFetch<undefined>(`/api/v1/store/grn-drafts/${String(id)}`, { method: 'DELETE' });
export const fetchDocs = (grnId: string) =>
  apiFetch<GrnDoc[]>(`/api/v1/store/grns/${grnId}/documents`);
export const uploadDoc = (grnId: string, kind: 'INVOICE' | 'PHOTO', file: File) =>
  apiUpload<GrnDoc[]>(`/api/v1/store/grns/${grnId}/documents?kind=${kind}`, file);
export const docUrl = (grnId: string, fileId: number) =>
  `/api/v1/store/grns/${grnId}/documents/${String(fileId)}`;
export const fetchInsights = () => apiFetch<Insights>('/api/v1/store/insights');

/**
 * Reads a supplier bill saved as CSV: a header row (it may sit under the firm's name) with
 * columns named like code/item, batch, mfg, expiry, qty, received, rate, mrp; a totals row is
 * skipped. Dates may be dd-mm-yyyy, dd/mm/yyyy or yyyy-mm-dd.
 */
export interface CsvRow {
  item: string;
  batchNo: string;
  mfgDate: string;
  expiryDate: string;
  invoiceQty: string;
  receivedQty: string;
  rate: string;
  mrp: string;
}

function cells(line: string): string[] {
  const out: string[] = [];
  let cur = '';
  let quoted = false;
  for (const ch of line) {
    if (ch === '"') quoted = !quoted;
    else if (ch === ',' && !quoted) {
      out.push(cur.trim());
      cur = '';
    } else cur += ch;
  }
  out.push(cur.trim());
  return out;
}

function isoDate(v: string): string {
  const s = v.trim();
  if (/^\d{4}-\d{2}-\d{2}$/.test(s)) return s;
  const m = /^(\d{1,2})[-/](\d{1,2})[-/](\d{2,4})$/.exec(s);
  if (!m) return '';
  const [, d = '', mo = '', y = ''] = m;
  const year = y.length === 2 ? `20${y}` : y;
  return `${year}-${mo.padStart(2, '0')}-${d.padStart(2, '0')}`;
}

export function parseBillCsv(text: string): CsvRow[] {
  const lines = text.split(/\r?\n/).filter((l) => l.trim() !== '');
  const want: Record<keyof CsvRow, RegExp> = {
    item: /^(code|item|item code|item name|product|particulars|description|name)$/i,
    batchNo: /^(batch|batch no|batch no\.|batchno)$/i,
    mfgDate: /^(mfg|mfg date|manufacture date)$/i,
    expiryDate: /^(exp|expiry|expiry date|exp date)$/i,
    invoiceQty: /^(qty|quantity|invoice qty|billed qty)$/i,
    receivedQty: /^(received|received qty|recd qty)$/i,
    rate: /^(rate|purchase rate|ptr|price)$/i,
    mrp: /^(mrp)$/i,
  };
  const headerAt = lines.findIndex((l) => {
    const c = cells(l);
    return c.some((x) => want.item.test(x)) && c.some((x) => want.invoiceQty.test(x));
  });
  if (headerAt < 0) return [];
  const head = cells(lines[headerAt] ?? '');
  const col = (k: keyof CsvRow) => head.findIndex((h) => want[k].test(h));
  const idx = Object.fromEntries(
    (Object.keys(want) as (keyof CsvRow)[]).map((k) => [k, col(k)]),
  ) as Record<keyof CsvRow, number>;
  const get = (c: string[], k: keyof CsvRow) => (idx[k] >= 0 ? (c[idx[k]] ?? '') : '');
  return lines
    .slice(headerAt + 1)
    .map(cells)
    .filter((c) => get(c, 'item') !== '' && !/^(total|grand total)/i.test(get(c, 'item')))
    .map((c) => {
      const qty = get(c, 'invoiceQty');
      return {
        item: get(c, 'item'),
        batchNo: get(c, 'batchNo'),
        mfgDate: isoDate(get(c, 'mfgDate')),
        expiryDate: isoDate(get(c, 'expiryDate')),
        invoiceQty: qty,
        receivedQty: get(c, 'receivedQty') || qty,
        rate: get(c, 'rate'),
        mrp: get(c, 'mrp'),
      };
    });
}
