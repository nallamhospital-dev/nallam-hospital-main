import { apiFetch } from '@/shared/api/http';

export type Gender = 'M' | 'F' | 'O';

export interface Patient {
  id: number;
  uhid: string;
  fullName: string;
  gender: Gender;
  dob: string;
  dobEstimated: boolean;
  ageYears: number;
  /** As people say it: "34y", "8 months", "12 days". */
  ageText: string;
  mobile: string;
  altMobile: string | null;
  email: string | null;
  address: string | null;
  city: string | null;
  pincode: string | null;
  guardianName: string | null;
  bloodGroup: string | null;
  allergies: string | null;
  whatsappConsent: boolean;
  registrationFeeStatus: 'NOT_APPLICABLE' | 'DUE' | 'PAID';
  registeredAt: string;
  registeredBy: string;
  version: number;
}

export interface PatientRow {
  id: number;
  uhid: string;
  fullName: string;
  gender: Gender;
  ageYears: number;
  /** As people say it: "34y", "8 months", "12 days". */
  ageText: string;
  mobile: string;
  address: string | null;
  city: string | null;
  allergies: string | null;
  dob: string;
  registeredAt: string;
}

export interface PatientPage {
  rows: PatientRow[];
  total: number;
  page: number;
  size: number;
}

export interface PatientSummary {
  total: number;
  registeredToday: number;
  withAllergies: number;
}

export interface Duplicate {
  patient: PatientRow;
  strong: boolean;
}

/** What the server takes; empty optional fields are sent as empty strings and stored as none. */
export interface PatientRequest {
  fullName: string;
  gender: Gender;
  dob: string | null;
  age: number | null;
  mobile: string;
  altMobile: string;
  email: string;
  address: string;
  city: string;
  pincode: string;
  guardianName: string;
  bloodGroup: string;
  allergies: string;
  whatsappConsent: boolean;
}

export const PATIENTS_KEY = ['patients'] as const;

export const fetchPatients = (
  q: string,
  gender: string,
  page: number,
  signal?: AbortSignal,
  sort?: string,
) => {
  const params = new URLSearchParams({ page: String(page) });
  if (q.trim()) params.set('q', q.trim());
  if (gender) params.set('gender', gender);
  if (sort) params.set('sort', sort);
  return apiFetch<PatientPage>(`/api/v1/patients?${params.toString()}`, signal ? { signal } : {});
};

export const fetchSummary = (signal?: AbortSignal) =>
  apiFetch<PatientSummary>('/api/v1/patients/summary', signal ? { signal } : {});

export const fetchPatient = (id: string, signal?: AbortSignal) =>
  apiFetch<Patient>(`/api/v1/patients/${encodeURIComponent(id)}`, signal ? { signal } : {});

export const registerPatient = (patient: PatientRequest, differentPerson: boolean) =>
  apiFetch<Patient>('/api/v1/patients', { method: 'POST', body: { patient, differentPerson } });

export const updatePatient = (id: number, patient: PatientRequest, version: number) =>
  apiFetch<Patient>(`/api/v1/patients/${String(id)}`, {
    method: 'PUT',
    body: { patient, version },
  });

export const checkDuplicates = (
  body: {
    fullName: string;
    mobile: string;
    dob: string | null;
    age: number | null;
    excludeId?: number;
  },
  signal?: AbortSignal,
) =>
  apiFetch<Duplicate[]>('/api/v1/patients/duplicate-check', {
    method: 'POST',
    body,
    ...(signal ? { signal } : {}),
  });

export const GENDER_LABEL: Record<Gender, string> = { M: 'Male', F: 'Female', O: 'Other' };

/** "9876543210" → "+91 98765 43210", as the demo shows numbers. */
export function showMobile(digits: string | null): string {
  if (!digits) return '';
  return `+91 ${digits.slice(0, 5)} ${digits.slice(5)}`;
}
