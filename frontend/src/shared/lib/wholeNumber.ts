/** What is wrong with a typed quantity, or null. Nothing is rounded: the person corrects it. */
export function wholeProblem(text: string, min: number, max: number): string | null {
  const n = Number(text);
  if (text.trim() === '' || Number.isNaN(n)) return 'Enter a number';
  if (!Number.isInteger(n)) return 'Whole numbers only';
  if (n < min) return min === 1 ? 'Enter 1 or more' : `Not less than ${String(min)}`;
  if (n > max) return `Not more than ${String(max)}`;
  return null;
}

/** The number for a running total; a quantity still being corrected counts as nothing. */
export function wholeOrZero(text: string): number {
  const n = Number(text);
  return Number.isInteger(n) && n > 0 ? n : 0;
}
