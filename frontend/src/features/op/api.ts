import type { PaymentPart } from '@/features/payments/api';
import { apiFetch } from '@/shared/api/http';
import type { BadgeTone } from '@/shared/ui/Badge';

export type VisitType = 'NEW' | 'REVISIT' | 'FOLLOW_UP' | 'EMERGENCY';
export type VisitStatus =
  | 'WAITING'
  | 'VITALS_DONE'
  | 'IN_CONSULTATION'
  | 'COMPLETED'
  | 'REFERRED_IP'
  | 'NO_SHOW'
  | 'CANCELLED';

export interface DoctorOption {
  id: number;
  name: string;
  qualification: string | null;
  departmentName: string;
  room: string | null;
  newFee: number;
  revisitFee: number;
  availableToday: boolean;
  hoursToday: string | null;
  waiting: number;
}

export interface FeePreview {
  visitType: VisitType;
  fee: number;
  registrationFeeStatus: string;
  note: string | null;
}

export interface Visit {
  id: number;
  businessDate: string;
  token: string;
  patientId: number;
  uhid: string;
  patientName: string;
  gender: string;
  age: string;
  mobile: string;
  allergies: string | null;
  doctorId: number;
  doctorName: string;
  departmentName: string;
  room: string | null;
  visitType: VisitType;
  emergency: boolean;
  fee: number;
  billId: number | null;
  billNo: string | null;
  feeStatus: 'FREE' | 'PAID' | 'PENDING';
  status: VisitStatus;
  skips: number;
  vitals: Record<string, string> | null;
  createdAt: string;
  calledAt: string | null;
  completedAt: string | null;
  cancelReason: string | null;
  admitReason: string | null;
}

export interface DoctorDay {
  doctorId: number;
  doctorName: string;
  departmentName: string;
  room: string | null;
  waiting: number;
  feePending: number;
  seen: number;
  nowServing: string | null;
}

export interface Desk {
  date: string;
  doctors: DoctorDay[];
  visits: Visit[];
}

export interface VisitPage {
  rows: Visit[];
  total: number;
  page: number;
  size: number;
}

export interface RxLine {
  lineNo: number;
  itemId: number;
  itemName: string;
  dose: string;
  frequency: string;
  days: number;
  instructions: string | null;
  qty: number;
}

export interface TestLine {
  lineNo: number;
  tariffId: number;
  name: string;
}

export interface CaseSheet {
  complaints: string | null;
  history: string | null;
  examination: string | null;
  diagnosis: string | null;
  advice: string | null;
  followUpDate: string | null;
  locked: boolean;
  prescription: RxLine[];
  tests: TestLine[];
  testBillNo: string | null;
}

export interface VisitDetail {
  visit: Visit;
  caseSheet: CaseSheet | null;
  pastVisits: Visit[];
}

export interface DisplayDoctor {
  doctorName: string;
  room: string | null;
  nowServing: string | null;
  nowName: string | null;
  next: string[];
}

export interface Option {
  id: number;
  code: string;
  name: string;
  hint: string | null;
}

export interface RxInput {
  itemId: number;
  dose: string;
  frequency: string;
  days: number;
  instructions: string;
}

export interface SheetInput {
  complaints: string;
  history: string;
  examination: string;
  diagnosis: string;
  advice: string;
  followUpDate: string | null;
  prescription: RxInput[];
  tests: number[];
  admitReason?: string;
}

export const OP_KEY = ['op'] as const;
export const visitKey = (id: number | string) => ['op', 'visit', String(id)] as const;

const withDoctor = (path: string, doctorId: number | null) =>
  doctorId ? `${path}${path.includes('?') ? '&' : '?'}doctorId=${String(doctorId)}` : path;

export const fetchDoctorsToday = (signal?: AbortSignal) =>
  apiFetch<DoctorOption[]>('/api/v1/op/doctors-today', signal ? { signal } : {});

export const fetchFeePreview = (
  patientId: number,
  doctorId: number,
  emergency: boolean,
  signal?: AbortSignal,
) =>
  apiFetch<FeePreview>(
    `/api/v1/op/fee-preview?patientId=${String(patientId)}&doctorId=${String(doctorId)}&emergency=${String(emergency)}`,
    signal ? { signal } : {},
  );

export const createVisit = (body: {
  patientId: number;
  doctorId: number;
  emergency: boolean;
  payment: PaymentPart[];
}) => apiFetch<Visit>('/api/v1/op/visits', { method: 'POST', body });

export const fetchDesk = (signal?: AbortSignal) =>
  apiFetch<Desk>('/api/v1/op/desk', signal ? { signal } : {});

export const fetchRegister = (p: {
  from: string;
  to: string;
  q: string;
  status: string;
  visitType: string;
  page: number;
}) => {
  const s = new URLSearchParams({ from: p.from, to: p.to, page: String(p.page), size: '25' });
  if (p.q.trim()) s.set('q', p.q.trim());
  if (p.status) s.set('status', p.status);
  if (p.visitType) s.set('visitType', p.visitType);
  return apiFetch<VisitPage>(`/api/v1/op/visits?${s.toString()}`);
};

export const fetchVisit = (id: number | string, signal?: AbortSignal) =>
  apiFetch<VisitDetail>(`/api/v1/op/visits/${String(id)}`, signal ? { signal } : {});

export const cancelVisit = (id: number, reason: string) =>
  apiFetch<Visit>(`/api/v1/op/visits/${String(id)}/cancel`, { method: 'POST', body: { reason } });

export const markPrinted = (id: number) =>
  apiFetch<{ copy: number }>(`/api/v1/op/visits/${String(id)}/printed`, {
    method: 'POST',
    body: {},
  });

export const fetchVitalsQueue = (signal?: AbortSignal) =>
  apiFetch<Visit[]>('/api/v1/op/vitals-queue', signal ? { signal } : {});

export const saveVitals = (id: number, vitals: Record<string, string>) =>
  apiFetch<Visit>(`/api/v1/op/visits/${String(id)}/vitals`, { method: 'PUT', body: vitals });

export const fetchQueue = (doctorId: number | null, signal?: AbortSignal) =>
  apiFetch<Visit[]>(withDoctor('/api/v1/op/queue', doctorId), signal ? { signal } : {});

export const callNext = (doctorId: number | null) =>
  apiFetch<Visit>(withDoctor('/api/v1/op/queue/next', doctorId), { method: 'POST', body: {} });

export const queueAction = (
  id: number,
  action: 'call' | 'skip' | 'restore',
  doctorId: number | null,
) =>
  apiFetch<Visit>(withDoctor(`/api/v1/op/visits/${String(id)}/${action}`, doctorId), {
    method: 'POST',
    body: {},
  });

export const saveSheet = (id: number, sheet: SheetInput, doctorId: number | null) =>
  apiFetch<VisitDetail>(withDoctor(`/api/v1/op/visits/${String(id)}/case-sheet`, doctorId), {
    method: 'PUT',
    body: sheet,
  });

export const completeVisit = (
  id: number,
  sheet: SheetInput,
  admit: boolean,
  doctorId: number | null,
) =>
  apiFetch<VisitDetail>(
    withDoctor(
      `/api/v1/op/visits/${String(id)}/${admit ? 'advise-admission' : 'complete'}`,
      doctorId,
    ),
    { method: 'POST', body: sheet },
  );

export const fetchDisplay = (signal?: AbortSignal) =>
  apiFetch<DisplayDoctor[]>('/api/v1/op/display', signal ? { signal } : {});

export const fetchPatientVisits = (patientId: number) =>
  apiFetch<Visit[]>(`/api/v1/op/patients/${String(patientId)}/visits`);

export const fetchVisitedThisMonth = () =>
  apiFetch<{ patients: number }>('/api/v1/op/visited-this-month');

export const searchMedicines = (q: string, signal?: AbortSignal) =>
  apiFetch<Option[]>(`/api/v1/op/medicines?q=${encodeURIComponent(q)}`, signal ? { signal } : {});

export const searchTests = (q: string, signal?: AbortSignal) =>
  apiFetch<Option[]>(`/api/v1/op/tests?q=${encodeURIComponent(q)}`, signal ? { signal } : {});

export const TYPE_LABEL: Record<VisitType, string> = {
  NEW: 'New',
  REVISIT: 'Revisit',
  FOLLOW_UP: 'Free follow-up',
  EMERGENCY: 'Emergency',
};

export const STATUS_LABEL: Record<VisitStatus, string> = {
  WAITING: 'Waiting',
  VITALS_DONE: 'Vitals done',
  IN_CONSULTATION: 'With doctor',
  COMPLETED: 'Completed',
  REFERRED_IP: 'Advised admission',
  NO_SHOW: 'No show',
  CANCELLED: 'Cancelled',
};

export const STATUS_TONE: Record<VisitStatus, BadgeTone> = {
  WAITING: 'warning',
  VITALS_DONE: 'info',
  IN_CONSULTATION: 'purple',
  COMPLETED: 'success',
  REFERRED_IP: 'danger',
  NO_SHOW: 'muted',
  CANCELLED: 'muted',
};

export const VITAL_FIELDS = [
  ['bp', 'BP', 'mmHg', '120/80'],
  ['pulse', 'Pulse', '/min', '72'],
  ['temp', 'Temp', '°F', '98.6'],
  ['spo2', 'SpO₂', '%', '98'],
  ['rr', 'Resp. rate', '/min', '16'],
  ['weight', 'Weight', 'kg', '60'],
  ['height', 'Height', 'cm', '160'],
  ['grbs', 'GRBS', 'mg/dL', '110'],
] as const;

export const FREQUENCIES = [
  '1-0-1',
  '1-1-1',
  '1-0-0',
  '0-0-1',
  '0-1-0',
  '1-1-1-1',
  'SOS',
  'HS',
  'STAT',
];

export const isOpen = (s: VisitStatus) =>
  s === 'WAITING' || s === 'VITALS_DONE' || s === 'IN_CONSULTATION';
