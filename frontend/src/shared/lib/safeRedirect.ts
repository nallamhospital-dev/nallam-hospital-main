/**
 * Where to go after sign-in. Only paths inside this app are accepted, so a crafted link
 * (?next=//evil.example or ?next=https://…) cannot send staff to another site.
 */
export function safeRedirect(next: string | null | undefined, fallback = '/home'): string {
  if (!next || !next.startsWith('/') || next.startsWith('//') || next.startsWith('/\\')) {
    return fallback;
  }
  if (next.startsWith('/login')) return fallback;
  return next;
}
