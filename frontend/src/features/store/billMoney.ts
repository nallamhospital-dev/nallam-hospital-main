import type { Price } from './api';

interface Billed {
  item: { id: number };
  invoiceQty: string;
  rate: string;
}

const RATE = /^\d+(\.\d{1,2}0*)?$/;
const paise = (rupees: string | number) => Math.round(Number(rupees) * 100);

export interface PriceChange {
  last: number;
  date: string;
  supplier: string;
  up: boolean;
  /** Whole-number text such as "13.3"; empty when the last purchase was free. */
  pct: string;
}

/** Null when the item was never bought, the rate is not typed yet, or it did not change. */
export function priceChange(rate: string, p: Price | undefined): PriceChange | null {
  if (!RATE.test(rate) || p?.lastRate == null || p.lastDate == null) return null;
  const now = paise(rate);
  const last = paise(p.lastRate);
  if (now === last) return null;
  return {
    last: p.lastRate,
    date: p.lastDate,
    supplier: p.lastSupplier ?? '',
    up: now > last,
    pct: last === 0 ? '' : String(Number(((Math.abs(now - last) * 100) / last).toFixed(1))),
  };
}

/** Never blocks (free goods and odd bills are real); it only asks the person to look again. */
export function priceDoubt(rate: string, mrp: string): string | null {
  if (!RATE.test(rate)) return null;
  if (paise(rate) === 0) return 'Rate is ₹0. Is it free?';
  return RATE.test(mrp) && paise(mrp) < paise(rate) ? 'MRP is below the rate' : null;
}

/** What the bill should add up to with GST: billed quantity, rounded per line like the server. */
export function billedTotal(rows: Billed[], prices: Map<number, Price>): number {
  return (
    rows.reduce((sum, r) => {
      const amount = paise(r.rate || 0) * (Number(r.invoiceQty) || 0);
      return sum + amount + Math.round((amount * (prices.get(r.item.id)?.gstPct ?? 0)) / 100);
    }, 0) / 100
  );
}

/** Suppliers round their total to the rupee, so less than ₹1 is not a difference. */
export const billDiffers = (diff: number | null | undefined): diff is number =>
  diff != null && Math.abs(diff) >= 1;
