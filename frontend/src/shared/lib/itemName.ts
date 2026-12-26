/**
 * The name the server will give a new item (ItemName.java): a strength the brand already carries is
 * not said twice, so "Dolo 650" with "650 mg" is "Dolo 650 mg".
 */
export function itemName(brand: string, strength: string): string {
  const b = brand.trim();
  const s = strength.trim();
  if (!s) return b;
  if (` ${b.toLowerCase()} `.includes(` ${s.toLowerCase()} `)) return b;
  const number = /^[\d.]+/.exec(s)?.[0] ?? '';
  return number && b.endsWith(` ${number}`) ? b + s.slice(number.length) : `${b} ${s}`;
}
