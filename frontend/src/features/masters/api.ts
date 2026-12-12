import { ApiRequestError, apiFetch } from '@/shared/api/http';

/** Money and quantities arrive as decimal strings ("350.00"), never as floats. */
export type Decimal = `${number}`;

export interface Department {
  id: number;
  code: string;
  name: string;
  active: boolean;
  version: number;
}

export interface Doctor {
  id: number;
  userId: number | null;
  userName: string | null;
  departmentId: number;
  departmentName: string;
  name: string;
  qualification: string | null;
  registrationNo: string | null;
  room: string | null;
  phone: string | null;
  feeNew: Decimal;
  feeRevisit: Decimal;
  ipVisitFee: Decimal;
  days: number[];
  start: string | null;
  end: string | null;
  active: boolean;
  version: number;
}

export interface DoctorRequest {
  name: string;
  departmentId: number;
  qualification: string;
  registrationNo: string;
  room: string;
  phone: string;
  feeNew: string;
  feeRevisit: string;
  ipVisitFee: string;
  days: number[];
  start: string;
  end: string;
  userId: number | null;
  active: boolean;
  version: number;
}

export interface LoginChoice {
  id: number;
  name: string;
}

export type ServiceCategory = 'INVESTIGATION' | 'PROCEDURE' | 'OT' | 'NURSING_SERVICE' | 'OTHER';
export type Unit = 'EACH' | 'HOUR' | 'DAY';

export interface Service {
  id: number;
  code: string;
  name: string;
  category: ServiceCategory;
  rate: Decimal;
  unit: Unit;
  opAllowed: boolean;
  ipAllowed: boolean;
  nonPayable: boolean;
  active: boolean;
  version: number;
}

export interface ServiceRequest {
  code: string;
  name: string;
  category: ServiceCategory;
  rate: string;
  unit: Unit;
  opAllowed: boolean;
  ipAllowed: boolean;
  nonPayable: boolean;
  active: boolean;
  reason: string;
  version: number;
}

export interface PriceChange {
  version: number;
  oldRate: Decimal | null;
  newRate: Decimal;
  reason: string | null;
  changedAt: string;
  changedBy: string;
}

export interface BedCategory {
  code: string;
  label: string;
  bedRate: Decimal | null;
  nursingRate: Decimal | null;
  suggestedAdvance: Decimal | null;
  activeBeds: number;
}

export interface BedRateRequest {
  code: string;
  bedRate: string | null;
  nursingRate: string | null;
  suggestedAdvance: string | null;
}

export interface Bed {
  id: number;
  code: string;
  active: boolean;
}

export interface Ward {
  id: number;
  code: string;
  name: string;
  category: string;
  floor: string | null;
  active: boolean;
  version: number;
  beds: Bed[];
}

export interface WardRequest {
  code: string;
  name: string;
  category: string;
  floor: string;
  active: boolean;
  version: number;
}

export type ItemType = 'MEDICINE' | 'CONSUMABLE' | 'GENERAL';

export interface Item {
  id: number;
  code: string;
  itemType: ItemType;
  brandName: string;
  genericName: string | null;
  composition: string | null;
  strength: string | null;
  form: string | null;
  manufacturer: string | null;
  category: string | null;
  unit: string;
  packSize: string | null;
  purchaseUnit: string | null;
  conversion: number;
  hsnCode: string | null;
  gstPct: Decimal;
  reorderLevel: Decimal;
  minStockLevel: Decimal;
  storage: string | null;
  barcode: string | null;
  active: boolean;
  version: number;
}

export interface ItemRequest {
  itemType: ItemType;
  brandName: string;
  genericName: string;
  composition: string;
  strength: string;
  form: string;
  manufacturer: string;
  category: string;
  unit: string;
  packSize: string;
  purchaseUnit: string;
  conversion: number;
  hsnCode: string;
  gstPct: string;
  reorderLevel: string;
  minStockLevel: string;
  storage: string;
  barcode: string;
  version: number;
}

export interface ItemPage {
  rows: Item[];
  total: number;
  page: number;
  size: number;
  activeByType: Partial<Record<ItemType, number>>;
  categories: string[];
  forms: string[];
}

export interface ItemFilter {
  q: string;
  type: ItemType | '';
  category: string;
  form: string;
  active: '' | 'true' | 'false';
  page: number;
  /** "column,asc|desc"; left out for the server's default order (item name A to Z). */
  sort?: string;
}

export interface Supplier {
  id: number;
  code: string;
  name: string;
  contactPerson: string;
  phone: string;
  email: string | null;
  address: string;
  gstNumber: string;
  drugLicenceNo: string | null;
  status: 'ACTIVE' | 'INACTIVE';
  remarks: string | null;
  version: number;
}

export type SupplierRequest = Omit<Supplier, 'id' | 'code'>;

export const MASTERS_KEY = ['masters'] as const;
export const DEPARTMENTS_KEY = [...MASTERS_KEY, 'departments'] as const;
export const DOCTORS_KEY = [...MASTERS_KEY, 'doctors'] as const;
export const TARIFF_KEY = [...MASTERS_KEY, 'tariff'] as const;
export const BEDS_KEY = [...MASTERS_KEY, 'beds'] as const;
export const ITEMS_KEY = [...MASTERS_KEY, 'items'] as const;
export const SUPPLIERS_KEY = [...MASTERS_KEY, 'suppliers'] as const;

const BASE = '/api/v1/masters';
const opts = (signal?: AbortSignal) => (signal ? { signal } : {});

export const fetchDepartments = (signal?: AbortSignal) =>
  apiFetch<Department[]>(`${BASE}/departments`, opts(signal));
export const addDepartment = (body: { code: string; name: string }) =>
  apiFetch<Department>(`${BASE}/departments`, { method: 'POST', body });
export const updateDepartment = (
  id: number,
  body: { name: string; active: boolean; version: number },
) => apiFetch<Department>(`${BASE}/departments/${String(id)}`, { method: 'PUT', body });

export const fetchDoctors = (signal?: AbortSignal) =>
  apiFetch<Doctor[]>(`${BASE}/doctors`, opts(signal));
export const fetchDoctorLogins = (signal?: AbortSignal) =>
  apiFetch<LoginChoice[]>(`${BASE}/doctors/logins`, opts(signal));
export const saveDoctor = (id: number | null, body: DoctorRequest) =>
  id === null
    ? apiFetch<Doctor>(`${BASE}/doctors`, { method: 'POST', body })
    : apiFetch<Doctor>(`${BASE}/doctors/${String(id)}`, { method: 'PUT', body });

export const fetchServices = (signal?: AbortSignal) =>
  apiFetch<Service[]>(`${BASE}/tariff`, opts(signal));
export const saveService = (id: number | null, body: ServiceRequest) =>
  id === null
    ? apiFetch<Service>(`${BASE}/tariff`, { method: 'POST', body })
    : apiFetch<Service>(`${BASE}/tariff/${String(id)}`, { method: 'PUT', body });
export const fetchPriceHistory = (id: number, signal?: AbortSignal) =>
  apiFetch<PriceChange[]>(`${BASE}/tariff/${String(id)}/history`, opts(signal));

export const fetchBedCategories = (signal?: AbortSignal) =>
  apiFetch<BedCategory[]>(`${BASE}/bed-categories`, opts(signal));
export const saveBedRates = (categories: BedRateRequest[]) =>
  apiFetch<BedCategory[]>(`${BASE}/bed-categories`, { method: 'PUT', body: { categories } });
export const fetchWards = (signal?: AbortSignal) => apiFetch<Ward[]>(`${BASE}/wards`, opts(signal));
export const saveWard = (id: number | null, body: WardRequest) =>
  id === null
    ? apiFetch<Ward>(`${BASE}/wards`, { method: 'POST', body })
    : apiFetch<Ward>(`${BASE}/wards/${String(id)}`, { method: 'PUT', body });
export const addBed = (wardId: number, code: string) =>
  apiFetch<Ward>(`${BASE}/wards/${String(wardId)}/beds`, { method: 'POST', body: { code } });
export const setBedActive = (bedId: number, active: boolean) =>
  apiFetch<Ward>(`${BASE}/beds/${String(bedId)}`, { method: 'PUT', body: { active } });

export function itemQuery(f: ItemFilter): string {
  const params = new URLSearchParams();
  if (f.q.trim()) params.set('q', f.q.trim());
  if (f.type) params.set('type', f.type);
  if (f.category) params.set('category', f.category);
  if (f.form) params.set('form', f.form);
  if (f.active) params.set('active', f.active);
  params.set('page', String(f.page));
  if (f.sort) params.set('sort', f.sort);
  return params.toString();
}

export const fetchItems = (f: ItemFilter, signal?: AbortSignal) =>
  apiFetch<ItemPage>(`${BASE}/items?${itemQuery(f)}`, opts(signal));
export const saveItem = (id: number | null, body: ItemRequest) =>
  id === null
    ? apiFetch<Item>(`${BASE}/items`, { method: 'POST', body })
    : apiFetch<Item>(`${BASE}/items/${String(id)}`, { method: 'PUT', body });
export const setItemActive = (item: Item, active: boolean) =>
  apiFetch<Item>(`${BASE}/items/${String(item.id)}/active`, {
    method: 'PUT',
    body: { active, version: item.version },
  });

export const fetchSuppliers = (signal?: AbortSignal) =>
  apiFetch<Supplier[]>(`${BASE}/suppliers`, opts(signal));
export const saveSupplier = (id: number | null, body: SupplierRequest) =>
  id === null
    ? apiFetch<Supplier>(`${BASE}/suppliers`, { method: 'POST', body })
    : apiFetch<Supplier>(`${BASE}/suppliers/${String(id)}`, { method: 'PUT', body });

/** The server's own words for a refused change; a plain line when it cannot be reached. */
export function messageOf(error: unknown): string {
  return error instanceof ApiRequestError
    ? error.message
    : 'The server could not be reached. Check the network and try again.';
}

export const DAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'] as const;

export const CATEGORY_LABEL: Record<ServiceCategory, string> = {
  INVESTIGATION: 'Investigation',
  PROCEDURE: 'Procedure',
  OT: 'OT & surgery',
  NURSING_SERVICE: 'Nursing service',
  OTHER: 'Other',
};

export const ITEM_TYPE: Record<ItemType, { label: string; many: string; hint: string }> = {
  MEDICINE: {
    label: 'Medicine',
    many: 'Medicines',
    hint: 'Tablets, syrups, injections, IV fluids — sold by the pharmacy',
  },
  CONSUMABLE: {
    label: 'Consumable',
    many: 'Consumables',
    hint: 'Syringes, cannulas, gloves, cotton — used on patients',
  },
  GENERAL: {
    label: 'General item',
    many: 'General items',
    hint: 'Cleaning, stationery, linen, bill rolls — no expiry',
  },
};
export const ITEM_TYPES: readonly ItemType[] = ['MEDICINE', 'CONSUMABLE', 'GENERAL'];

// The demo's pick-lists (medicines.js, stock-items.js, data/medicine-categories.json).
export const FORMS = [
  'Tablet',
  'Capsule',
  'Syrup',
  'Injection',
  'Cream',
  'Ointment',
  'Drops',
  'IV Fluid',
  'Powder',
  'Inhaler',
  'Consumable',
] as const;
export const UNITS = [
  'Strip',
  'Bottle',
  'Vial',
  'Ampoule',
  'Tube',
  'Piece',
  'Pair',
  'Box',
  'Roll',
  'Sachet',
  'Pack',
  'Can',
  'Ream',
  'Litre',
  'Kg',
  'Set',
] as const;
export const MEDICINE_CATEGORIES = [
  'Analgesic',
  'Antibiotic',
  'Gastrointestinal',
  'Antidiabetic',
  'Cardiovascular',
  'Respiratory',
  'Vitamins & Supplements',
  'Antiemetic',
  'Dermatology',
  'Ophthalmic / ENT',
  'IV Fluids',
  'Medical Consumables',
] as const;
export const GENERAL_GROUPS = [
  'Housekeeping',
  'Stationery',
  'Linen',
  'Kitchen & Pantry',
  'Maintenance',
  'Other',
] as const;
export const GST_RATES = ['0', '5', '12', '18', '28'] as const;
