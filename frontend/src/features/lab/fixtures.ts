import type { LabTest, LabVisit } from './api';

export const aLabTest = (
  over: Partial<Omit<LabTest, 'test'>> & { test?: Partial<LabTest['test']> } = {},
): LabTest => ({
  id: 11,
  active: true,
  version: 1,
  updatedAt: '2026-12-26T10:00:00',
  updatedBy: 'Asha Admin',
  ...over,
  test: {
    code: 'CBC',
    name: 'Complete Blood Count',
    price: 350,
    department: 'Haematology',
    sampleType: 'Blood (EDTA)',
    container: 'EDTA',
    tatHours: 4,
    method: null,
    note: null,
    rxRequired: false,
    consentRequired: false,
    confidential: false,
    notifiable: null,
    parameters: [
      {
        name: 'Haemoglobin',
        kind: 'NUM',
        unit: 'g/dL',
        low: 12,
        high: 17,
        critLow: 7,
        critHigh: 20,
        expected: null,
        ranges: [],
      },
    ],
    ...over.test,
  },
});

export const aVisit = (over: Partial<LabVisit> = {}): LabVisit => ({
  id: 5,
  sid: '20002512',
  token: 'L-009',
  cameBy: 'SELF',
  priority: 'ROUTINE',
  clinicalNotes: null,
  prescription: false,
  consentNeeded: false,
  consentGiven: false,
  pregnant: null,
  reportDueAt: '2026-12-26T16:30:00',
  reportKeepDays: 15,
  status: 'OPEN',
  tubes: [
    {
      code: '20002512-1',
      container: 'EDTA',
      sampleType: 'Blood (EDTA)',
      tests: ['Complete Blood Count'],
    },
  ],
  ...over,
});
