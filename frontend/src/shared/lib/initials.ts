/** The demo's initials(): "Dr. Meenakshi Sundaram" → "MS". */
export function initials(name: string): string {
  return (
    name
      .replace(/^Dr\.?\s*/i, '')
      .split(/\s+/)
      .filter(Boolean)
      .map((part) => part[0])
      .slice(0, 2)
      .join('')
      .toUpperCase() || '?'
  );
}
