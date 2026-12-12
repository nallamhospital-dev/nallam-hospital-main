import type { PayMode, PaymentPart } from './api';

export interface PayState {
  mode: PayMode;
  tendered: string;
  reference: string;
}

export const EMPTY_PAY: PayState = { mode: 'CASH', tendered: '', reference: '' };

/** The amount as one payment part for the server. */
export function partOf(state: PayState, amount: number): PaymentPart {
  const part: PaymentPart = { mode: state.mode, amount: amount.toFixed(2) };
  if (state.mode === 'CASH' && state.tendered.trim()) part.tendered = state.tendered.trim();
  if (state.mode !== 'CASH') part.reference = state.reference.trim();
  return part;
}
