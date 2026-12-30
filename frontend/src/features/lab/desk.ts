import { apiFetch } from '@/shared/api/http';
import type { Container } from './api';

/** Lab Part 2, slice L2a (docs/modules/07-lab-part2.md §9): the Lab Worklist's collection step. */
export const LAB_DESK_KEY = ['lab', 'desk'] as const;

export type Priority = 'ROUTINE' | 'URGENT' | 'STAT';
export type Stage = 'HOLD' | 'COLLECT' | 'RECEIVE' | 'NONE';
export type VisitType = 'OP' | 'REF' | 'SELF' | 'CAS';

export interface DeskPatient {
  id: number;
  name: string;
  uhid: string | null;
  gender: string | null;
  ageText: string | null;
  allergies: string | null;
}

export interface DeskRow {
  id: number;
  sid: string;
  token: string;
  tokenStatus: 'WAITING' | 'CALLED' | 'DONE';
  calledAt: string | null;
  type: VisitType;
  point: 'OPD' | 'CASUALTY';
  priority: Priority;
  patient: DeskPatient;
  tests: string[];
  gate: string;
  gateTone: string;
  stage: Stage;
  tubes: number;
  collected: number;
  onTheWay: number;
  toEnter: number;
  toVerify: number;
  critical: boolean;
  onTheWayCodes: string[];
  waitingSince: string;
  overTat: boolean;
  billNo: string | null;
  version: number;
}

export interface Worklist {
  collect: DeskRow[];
  receive: DeskRow[];
  results: DeskRow[];
  verify: DeskRow[];
  hold: DeskRow[];
}

export interface DeskTube {
  code: string;
  container: Container;
  sampleType: string;
  tests: string[];
  testCodes: string[];
  collectedAt: string | null;
  receivedAt: string | null;
}

export interface DeskVisit {
  id: number;
  sid: string;
  token: string;
  tokenStatus: 'WAITING' | 'CALLED' | 'DONE';
  type: VisitType;
  point: 'OPD' | 'CASUALTY';
  priority: Priority;
  patient: DeskPatient;
  doctor: string | null;
  clinicalNotes: string | null;
  createdAt: string;
  reportDueAt: string;
  gate: string;
  gateTone: string;
  cleared: boolean;
  stage: Stage;
  billNo: string | null;
  tubes: DeskTube[];
  version: number;
}

export interface LabDisplay {
  nowCalling: string | null;
  alsoCalled: string[];
  next: { token: string; priority: Priority }[];
  more: number;
}

export const TYPE_LONG: Record<VisitType, string> = {
  OP: 'OP — hospital doctor',
  REF: 'Outside doctor (referral)',
  SELF: 'Self request',
  CAS: 'Casualty (emergency)',
};

export const fetchWorklist = (signal?: AbortSignal) =>
  apiFetch<Worklist>('/api/v1/lab/worklist', signal ? { signal } : {});

export const fetchDeskVisit = (id: number, signal?: AbortSignal) =>
  apiFetch<DeskVisit>(`/api/v1/lab/desk/visits/${id}`, signal ? { signal } : {});

export const callToken = (id: number, version: number) =>
  apiFetch<DeskVisit>(`/api/v1/lab/desk/visits/${id}/call`, {
    method: 'POST',
    body: { version },
  });

export const collectTube = (id: number, code: string) =>
  apiFetch<DeskVisit>(`/api/v1/lab/desk/visits/${id}/collect`, {
    method: 'POST',
    body: { code },
  });

export const fetchLabDisplay = (signal?: AbortSignal) =>
  apiFetch<LabDisplay>('/api/v1/lab/display', signal ? { signal } : {});

/** Whole minutes since {@code since}; the worklist marks a row late past its step's limit. */
export function minutesSince(since: string, now: Date = new Date()): number {
  return Math.max(0, Math.round((now.getTime() - new Date(since).getTime()) / 60_000));
}

/** "12 min", "1 h 05 min" — how long a patient has waited, as the demo prints it. */
export function waited(since: string, now: Date = new Date()): string {
  const mins = minutesSince(since, now);
  if (mins < 60) return `${mins} min`;
  return `${Math.floor(mins / 60)} h ${String(mins % 60).padStart(2, '0')} min`;
}
