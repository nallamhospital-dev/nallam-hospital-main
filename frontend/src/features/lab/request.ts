import type { Consent, LabPriority } from './api';

export const NO_CONSENT: Consent = { counsellor: '', preTestDone: false, signed: false };

export const consentComplete = (c: Consent) =>
  c.counsellor.trim() !== '' && c.preTestDone && c.signed;

export interface LabRequest {
  priority: LabPriority;
  clinicalNotes: string;
  prescription: { fileId: number; name: string } | null;
  consent: Consent;
  pregnant: boolean | null;
}

export const EMPTY_REQUEST: LabRequest = {
  priority: 'ROUTINE',
  clinicalNotes: '',
  prescription: null,
  consent: NO_CONSENT,
  pregnant: null,
};
