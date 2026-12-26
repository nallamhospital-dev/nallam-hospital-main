import { apiFetch, apiUpload } from '@/shared/api/http';

export type Container = 'EDTA' | 'PLAIN' | 'FLUORIDE' | 'URINE';

export interface LabRange {
  label: string;
  sex: 'ANY' | 'M' | 'F';
  ageFromDays: number;
  ageToDays: number | null;
  pregnant: boolean;
  low: number;
  high: number;
  critLow: number | null;
  critHigh: number | null;
}

export interface LabParameter {
  name: string;
  kind: 'NUM' | 'TEXT';
  unit: string | null;
  low: number | null;
  high: number | null;
  critLow: number | null;
  critHigh: number | null;
  expected: string | null;
  ranges: LabRange[];
}

export interface LabTest {
  id: number;
  test: {
    code: string;
    name: string;
    price: number;
    department: string;
    sampleType: string;
    container: Container;
    tatHours: number;
    method: string | null;
    note: string | null;
    rxRequired: boolean;
    consentRequired: boolean;
    confidential: boolean;
    notifiable: 'TB' | 'IDSP' | null;
    parameters: LabParameter[];
  };
  active: boolean;
  version: number;
  updatedAt: string;
  updatedBy: string | null;
}

export interface LabTestVersion {
  version: number;
  changes: string[];
  reason: string;
  at: string;
  by: string;
}

export interface Consent {
  counsellor: string;
  preTestDone: boolean;
  signed: boolean;
}

export type LabPriority = 'ROUTINE' | 'URGENT' | 'STAT';

/** The lab side of a bill: its SID, token and tubes. */
export interface LabVisit {
  id: number;
  sid: string;
  token: string;
  cameBy: 'DOCTOR' | 'OUTSIDE' | 'SELF';
  priority: LabPriority;
  clinicalNotes: string | null;
  prescription: boolean;
  consentNeeded: boolean;
  consentGiven: boolean;
  pregnant: boolean | null;
  reportDueAt: string;
  reportKeepDays: number;
  status: string;
  tubes: { code: string; container: Container; sampleType: string; tests: string[] }[];
}

export const LAB_TESTS_KEY = ['lab', 'tests'] as const;

export const CONTAINER: Record<Container, { name: string; top: string }> = {
  EDTA: { name: 'EDTA', top: 'lavender top' },
  PLAIN: { name: 'Plain / serum', top: 'red top' },
  FLUORIDE: { name: 'Fluoride', top: 'grey top' },
  URINE: { name: 'Urine container', top: '' },
};

export const PRIORITY_LABEL: Record<LabPriority, string> = {
  ROUTINE: 'Routine',
  URGENT: 'Urgent',
  STAT: 'STAT',
};

const BASE = '/api/v1/lab/tests';
const one = (id: number | string) => `${BASE}/${encodeURIComponent(String(id))}`;

export const fetchLabTests = () => apiFetch<LabTest[]>(BASE);
export const fetchLabTest = (id: string) => apiFetch<LabTest>(one(id));
export const fetchLabTestVersions = (id: number) =>
  apiFetch<LabTestVersion[]>(`${one(id)}/versions`);

export const addLabTest = (test: object) => apiFetch<LabTest>(BASE, { method: 'POST', body: test });

export const changeLabTest = (id: number, version: number, reason: string, test: object) =>
  apiFetch<LabTest>(one(id), { method: 'PUT', body: { version, reason, test } });

export const offerLabTest = (id: number, version: number, reason: string, on: boolean) =>
  apiFetch<LabTest>(`${one(id)}/${on ? 'restart' : 'stop'}`, {
    method: 'POST',
    body: { version, reason },
  });

export const uploadPrescription = (patientId: number, file: File) =>
  apiUpload<{ fileId: number; name: string }>(
    `/api/v1/lab/prescriptions?patientId=${String(patientId)}`,
    file,
  );

export const prescriptionUrl = (visitId: number) =>
  `/api/v1/lab/visits/${String(visitId)}/prescription`;

export const giveConsent = (visitId: number, consent: Consent) =>
  apiFetch<LabVisit>(`/api/v1/lab/visits/${String(visitId)}/consent`, {
    method: 'POST',
    body: consent,
  });
