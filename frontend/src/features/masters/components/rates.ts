/** M-2 as the owner types: 0 or more, two decimals at most, below one crore. Null when fine. */
export function checkRate(value: string): string | null {
  const v = value.trim();
  if (v === '') return 'Enter an amount (0 if there is no charge).';
  if (!/^\d{1,7}(\.\d{1,2})?$/.test(v))
    return 'Enter an amount from ₹0 to ₹99,99,999.99, with at most 2 decimals (paise).';
  return null;
}
