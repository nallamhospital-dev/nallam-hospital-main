import type { QueryClient } from '@tanstack/react-query';
import type { Me } from '@/shared/api/auth';
import { ApiRequestError } from '@/shared/api/http';
import { CURRENT_USER_KEY } from './useCurrentUser';

/*
  Any API answer of 401 means the server session is gone (idle, 12 h limit, signed in elsewhere,
  ended by an administrator). The user is forgotten so the guard sends the screen to sign-in, and
  the server's plain-words reason is kept to show there.
*/
let reason: string | undefined;
let lastUserId: number | undefined;
let chosen = false;

export const IDLE_SIGN_OUT_MESSAGE =
  'You were signed out after a period of inactivity. Please sign in again.';

// The server says why the session ended; each of these carries a message meant for the user.
const SESSION_ENDED_CODES = new Set([
  'SESSION_EXPIRED',
  'SIGNED_IN_ELSEWHERE',
  'ACCOUNT_CHANGED_ELSEWHERE',
  'SESSION_ENDED_BY_ADMIN',
]);

export function handleSignedOut(error: unknown, client: QueryClient): void {
  if (!(error instanceof ApiRequestError) || error.status !== 401) return;
  if (client.getQueryData(CURRENT_USER_KEY) == null) return;
  forgetUser(client, SESSION_ENDED_CODES.has(error.code) ? error.message : undefined);
}

/** Sign-out from the menu: the next sign-in starts at Home, not at the page that was open. */
export function forgetUserOnRequest(client: QueryClient): void {
  forgetUser(client);
  chosen = true;
}

export function signedOutOnRequest(): boolean {
  return chosen;
}

/** The page asked for before signing in, unless it was left open by somebody else. */
export function pageAfterSignIn(next: string, userId: number): string {
  return lastUserId === undefined || lastUserId === userId ? next : '/home';
}

export function forgetUser(client: QueryClient, why?: string): void {
  reason = why;
  chosen = false;
  lastUserId = client.getQueryData<Me | null>(CURRENT_USER_KEY)?.id ?? lastUserId;
  client.removeQueries({ predicate: (q) => q.queryKey[0] !== 'auth' });
  client.setQueryData(CURRENT_USER_KEY, null);
}

export function signOutReason(): string | undefined {
  return reason;
}

export function clearSignOutReason(): void {
  reason = undefined;
  chosen = false;
}
