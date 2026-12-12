import { apiFetch } from '@/shared/api/http';
import type { PatientRequest } from '@/features/patient/api';

export type PayMode = 'CASH' | 'UPI' | 'CARD';

export interface PaymentPart {
  mode: PayMode;
  amount: string;
  tendered?: string;
  reference?: string;
}

export interface FeeInfo {
  amount: number | null;
  canCollect: boolean;
}

export interface Registered {
  patientId: number;
  uhid: string;
  feeStatus: 'NOT_APPLICABLE' | 'DUE' | 'PAID';
  receiptNo: string | null;
}

export interface ReceiptView {
  receipt: {
    receiptNo: string;
    kind: string;
    source: string;
    total: number;
    parts: {
      partNo: number;
      mode: PayMode | 'OTHER';
      amount: number;
      tendered: number | null;
      changeGiven: number | null;
      reference: string | null;
    }[];
    paidAt: string;
  };
  collectedBy: string;
  patient: { id: number; uhid: string; fullName: string } | null;
  purpose: string;
}

export const FEE_KEY = ['registration-fee'] as const;

export const fetchFee = () => apiFetch<FeeInfo>('/api/v1/registration-fee');

export const registerWithFee = (
  patient: PatientRequest,
  differentPerson: boolean,
  payment: PaymentPart[] | null,
) =>
  apiFetch<Registered>('/api/v1/registrations', {
    method: 'POST',
    body: payment ? { patient, differentPerson, payment } : { patient, differentPerson },
  });

export const collectFee = (patientId: number, payment: PaymentPart[]) =>
  apiFetch<Registered>(`/api/v1/patients/${String(patientId)}/registration-fee`, {
    method: 'POST',
    body: { payment },
  });

export const fetchReceipt = (receiptNo: string) =>
  apiFetch<ReceiptView>(`/api/v1/receipts/${encodeURIComponent(receiptNo)}`);

export const MODE_LABEL: Record<string, string> = {
  CASH: 'Cash',
  UPI: 'UPI',
  CARD: 'Card',
  OTHER: 'Other',
};
