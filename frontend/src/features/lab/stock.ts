import { apiFetch } from '@/shared/api/http';

/** Lab Part 3, slice L3a (docs/modules/07-lab-part2.md §9): lab items, stock, counts. */
export const LAB_STOCK_KEY = ['lab', 'stock'] as const;

export type ItemKind = 'REAGENT' | 'CARTRIDGE' | 'CARD' | 'STRIP' | 'QC' | 'TUBE';
export type Storage = 'ROOM' | 'COLD' | 'FROZEN';

export const KIND_TEXT: Record<ItemKind, string> = {
  REAGENT: 'Analyser reagent',
  CARTRIDGE: 'Cartridge',
  CARD: 'Rapid test card',
  STRIP: 'Strip',
  QC: 'QC control',
  TUBE: 'Tube / container',
};
export const STORAGE_TEXT: Record<Storage, string> = {
  ROOM: 'Room',
  COLD: '2–8 °C',
  FROZEN: 'Frozen',
};

export interface LabItem {
  id: number;
  code: string | null;
  name: string;
  kind: ItemKind;
  unit: string;
  packLabel: string;
  packSize: number;
  storage: Storage;
  openDays: number | null;
  askLevel: number;
  keepLevel: number;
  storeMin: number;
  gstPct: number;
  container: string | null;
  active: boolean;
  version: number;
}

export interface Lot {
  batchId: number;
  batchNo: string;
  expiryDate: string | null;
  qty: number;
  expired: boolean;
  expiring: boolean;
  quarantined: boolean;
}

export interface Shelf {
  item: LabItem;
  /** Usable units less what was used beyond the record; may be below zero. */
  qty: number;
  unrecorded: number;
  lots: Lot[];
  openUseBy: string | null;
  open: boolean;
  openPast: boolean;
  lastCounted: string | null;
}

export type UseKind = 'QC' | 'REPEAT' | 'WASTAGE';

export const USE_TEXT: Record<string, string> = {
  TEST: 'Used for a test',
  REPEAT: 'Repeat test',
  QC: 'QC run',
  WASTAGE: 'Wastage',
  EXPIRED: 'Expired, thrown away',
  COUNT: 'Count difference',
};

export interface UseLine {
  id: number;
  item: string;
  unit: string;
  kind: string;
  qty: number;
  unrecorded: number;
  tube: string | null;
  note: string | null;
  at: string;
  by: string | null;
}

export interface CountView {
  id: number;
  day: string;
  status: 'MATCHED' | 'SUBMITTED' | 'REVIEWED';
  countedAt: string;
  countedBy: string | null;
  reviewedBy: string | null;
  reviewNote: string | null;
  lines: { item: string; unit: string; system: number; counted: number }[];
}

export interface Used {
  itemId: number;
  item: string;
  unit: string;
  totals: {
    billed: number;
    run: number;
    used: number;
    qc: number;
    repeat: number;
    waste: number;
    countLoss: number;
  };
  consumed: number;
  unexplained: number;
  efficiency: number | null;
}

export interface Kit {
  tariffId: number;
  itemId: number;
  qty: number;
}

/** The store's request, as its API gives it (05-store §4). */
export interface LabRequest {
  id: number;
  requestNo: string;
  placeCode: string;
  status: 'REQUESTED' | 'ISSUED' | 'RECEIVED' | 'SHORT' | 'RESOLVED' | 'REJECTED' | 'CANCELLED';
  note: string | null;
  answer: string | null;
  requestedAt: string;
  requestedBy: string;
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

export const REQUEST_TEXT: Record<LabRequest['status'], string> = {
  REQUESTED: 'Asked',
  ISSUED: 'On the way',
  RECEIVED: 'Received',
  SHORT: 'Received short',
  RESOLVED: 'Short resolved',
  REJECTED: 'Refused',
  CANCELLED: 'Cancelled',
};

const opt = (signal?: AbortSignal) => (signal ? { signal } : {});
const post = <T>(path: string, body: unknown = {}) => apiFetch<T>(path, { method: 'POST', body });

export const fetchShelf = (signal?: AbortSignal) =>
  apiFetch<Shelf[]>('/api/v1/lab/stock', opt(signal));
export const recordUse = (b: { itemId: number; qty: number; kind: UseKind; note: string }) =>
  post<Shelf[]>('/api/v1/lab/stock/use', b);
export const openPack = (itemId: number) => post<Shelf[]>(`/api/v1/lab/stock/items/${itemId}/open`);
export const discardLot = (itemId: number, batchId: number) =>
  post<Shelf[]>(`/api/v1/lab/stock/items/${itemId}/lots/${batchId}/discard`);
export const fetchUses = (from: string, to: string, signal?: AbortSignal) =>
  apiFetch<UseLine[]>(`/api/v1/lab/stock/uses?from=${from}&to=${to}`, opt(signal));
export const fetchCounts = (signal?: AbortSignal) =>
  apiFetch<CountView[]>('/api/v1/lab/stock/counts', opt(signal));
export const submitCount = (lines: { itemId: number; qty: number }[]) =>
  post<CountView[]>('/api/v1/lab/stock/counts', { lines });
export const reviewCount = (id: number, note: string) =>
  post<CountView[]>(`/api/v1/lab/stock/counts/${id}/review`, { note });
export const fetchUsed = (from: string, to: string, signal?: AbortSignal) =>
  apiFetch<Used[]>(`/api/v1/lab/stock/used-vs-billed?from=${from}&to=${to}`, opt(signal));

export const fetchItems = (signal?: AbortSignal) =>
  apiFetch<LabItem[]>('/api/v1/lab/items', opt(signal));
export type ItemForm = Omit<LabItem, 'id' | 'code' | 'active'>;
export const saveItem = (id: number | null, form: ItemForm) =>
  id === null
    ? post<LabItem[]>('/api/v1/lab/items', form)
    : apiFetch<LabItem[]>(`/api/v1/lab/items/${id}`, { method: 'PUT', body: form });
export const setItemActive = (i: LabItem, active: boolean) =>
  post<LabItem[]>(`/api/v1/lab/items/${i.id}/active`, { version: i.version, active });
export const fetchKits = (tariffId: number, signal?: AbortSignal) =>
  apiFetch<Kit[]>(`/api/v1/lab/tests/${tariffId}/kits`, opt(signal));
export const saveKits = (tariffId: number, kits: { itemId: number; qty: number }[]) =>
  apiFetch<Kit[]>(`/api/v1/lab/tests/${tariffId}/kits`, { method: 'PUT', body: { kits } });

export const fetchLabRequests = async (signal?: AbortSignal) =>
  (await apiFetch<LabRequest[]>('/api/v1/store/requests', opt(signal))).filter(
    (r) => r.placeCode === 'LAB',
  );
export const askStore = (lines: { itemId: number; qty: number }[], note: string) =>
  post<LabRequest>('/api/v1/store/requests', { place: 'LAB', lines, note });
export const cancelRequest = (id: number) =>
  post<LabRequest>(`/api/v1/store/requests/${id}/cancel`);
export const receiveRequest = (id: number, lines: { batchId: number; qty: number }[]) =>
  post<LabRequest>(`/api/v1/store/requests/${id}/receive`, { lines });

/** Units already asked for or on the way, by item. */
export function coming(requests: LabRequest[]): Map<number, number> {
  const m = new Map<number, number>();
  for (const r of requests) {
    if (r.status !== 'REQUESTED' && r.status !== 'ISSUED') continue;
    for (const l of r.lines) m.set(l.itemId, (m.get(l.itemId) ?? 0) + l.askedQty);
  }
  return m;
}

/** Packs that fill the item up to "keep in lab" (source §16.5); 0 while there is enough. */
export function suggestedPacks(s: Shelf, onItsWay: number): number {
  if (!s.item.active || s.qty + onItsWay > s.item.askLevel) return 0;
  return Math.max(1, Math.ceil((s.item.keepLevel - s.qty - onItsWay) / s.item.packSize));
}

export const qtyText = (n: number) => String(Math.round(n * 100) / 100);

/** A date `days` ago as yyyy-mm-dd, in hospital time. */
export const dayAgo = (days: number) =>
  new Date(Date.now() - days * 86_400_000).toLocaleDateString('en-CA', {
    timeZone: 'Asia/Kolkata',
  });
