import type { CurrentShift, ShiftReport, ShiftRow, ShiftSetup } from './api';

export const aSetup = (over: Partial<ShiftSetup> = {}): ShiftSetup => ({
  slots: [
    { name: 'Morning', startHour: 8, endHour: 14 },
    { name: 'Evening', startHour: 14, endHour: 20 },
    { name: 'Night', startHour: 20, endHour: 8 },
  ],
  currentSlot: 'Morning',
  denominations: [500, 200, 100, 50, 20, 10, 5, 2, 1],
  defaultFloat: 1000,
  tolerance: 50,
  suggestedFloat: 1000,
  suggestedFrom: null,
  handoverTo: [{ id: 7, name: 'Priya Venkatesh' }],
  ...over,
});

export const aShiftRow = (over: Partial<ShiftRow> = {}): ShiftRow => ({
  id: 11,
  shiftNo: 'SFT-00011',
  userId: 3,
  userName: 'Kavya Ramesh',
  counter: 'MAIN',
  slotName: 'Morning',
  businessDate: '2026-12-13',
  startedAt: '2026-12-13T08:05:00',
  closedAt: null,
  openingFloat: 1000,
  expectedCash: null,
  countedCash: null,
  difference: null,
  handoverToId: null,
  handoverToName: null,
  handoverAmount: null,
  handoverAcceptedAt: null,
  status: 'OPEN',
  verifiedByName: null,
  version: 0,
  ...over,
});

export const aReport = (over: Partial<ShiftReport> = {}): ShiftReport => ({
  shift: aShiftRow(),
  closeNote: null,
  handoverNote: null,
  openingCount: { '500': 2 },
  closingCount: {},
  summary: {
    byMode: [
      { mode: 'CASH', in: 100, out: 0, net: 100 },
      { mode: 'UPI', in: 60, out: 0, net: 60 },
      { mode: 'CARD', in: 0, out: 0, net: 0 },
      { mode: 'OTHER', in: 0, out: 0, net: 0 },
    ],
    collected: 160,
    refunded: 0,
    online: 60,
    expectedCash: 1100,
    payments: 2,
    refunds: 0,
  },
  transactions: [
    {
      at: '2026-12-13T09:10:00',
      receiptNo: 'RCT-2026-000001',
      source: 'REG',
      kind: 'PAYMENT',
      mode: 'CASH',
      amount: 100,
      reference: null,
      userName: 'Kavya Ramesh',
    },
  ],
  canVerify: false,
  ...over,
});

export const aCurrent = (over: Partial<CurrentShift> = {}): CurrentShift => ({
  shift: null,
  pendingHandover: null,
  setup: aSetup(),
  ...over,
});
