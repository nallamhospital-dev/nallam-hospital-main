import { QueryClient } from '@tanstack/react-query';
import { afterEach, describe, expect, it } from 'vitest';
import { ApiRequestError } from '@/shared/api/http';
import { clearSignOutReason, handleSignedOut, signOutReason } from './signOut';
import { CURRENT_USER_KEY } from './useCurrentUser';

function signedInClient(): QueryClient {
  const client = new QueryClient();
  client.setQueryData(CURRENT_USER_KEY, { userId: 1 });
  return client;
}

function refused(code: string, message: string): ApiRequestError {
  return new ApiRequestError({ status: 401, code, message, fieldErrors: [], traceId: 't1' });
}

describe('handleSignedOut', () => {
  afterEach(() => {
    clearSignOutReason();
  });

  it.each([
    ['SESSION_EXPIRED', 'You were signed out after a period of inactivity. Please sign in again.'],
    ['SIGNED_IN_ELSEWHERE', 'Your account was used to sign in on another computer.'],
    ['ACCOUNT_CHANGED_ELSEWHERE', 'Your password was changed on another computer.'],
    ['SESSION_ENDED_BY_ADMIN', 'The hospital administrator ended your session.'],
  ])('keeps the server reason for %s to show on the sign-in page', (code, message) => {
    const client = signedInClient();
    handleSignedOut(refused(code, message), client);
    expect(client.getQueryData(CURRENT_USER_KEY)).toBeNull();
    expect(signOutReason()).toBe(message);
  });

  it('forgets the user without a reason for a plain not-signed-in answer', () => {
    const client = signedInClient();
    handleSignedOut(refused('NOT_SIGNED_IN', 'Please sign in.'), client);
    expect(client.getQueryData(CURRENT_USER_KEY)).toBeNull();
    expect(signOutReason()).toBeUndefined();
  });
});
