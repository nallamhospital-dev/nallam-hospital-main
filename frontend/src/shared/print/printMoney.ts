/** 1300 → "1,300.00": printed amounts, Indian grouping, no currency sign (as the templates). */
export const printMoney = (n: number) =>
  n.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
