/*
  Sign-in API (docs/modules/01-platform.md §4, §8). The session lives only in the HttpOnly cookie;
  these calls never see or keep a token (D-022).
*/
import { apiFetch } from './http';

export type SignInStage = 'MUST_CHANGE_PASSWORD' | 'MUST_SET_UP_TWO_STEP' | 'FULL';

export interface Me {
  id: number;
  username: string;
  fullName: string;
  designation: string | null;
  role: { code: string; name: string };
  stage: SignInStage;
  twoStepEnabled: boolean;
  /** False on staging, where two-step sign-in does not exist (D-026). */
  twoStepAvailable: boolean;
  permissions: string[];
  previousSignIn: { at: string; ip: string } | null;
  businessDate: string;
  serverTime: string;
  idleMinutes: number;
  /** Production: 12+ and not common; staging: 4+ and simple (D-026, D-039). */
  passwordRules: { minLength: number; description: string };
  /** Kept on the account, so a shared counter PC shows each user their own choice (D-029). */
  preferences: Preferences;
  /** Which server this is; staging is labelled so no one mistakes it for the live system (D-039). */
  environment: 'STAGING' | 'PRODUCTION';
}

export interface Preferences {
  theme: 'LIGHT' | 'DARK';
  sidebarCollapsed: boolean;
}

export function savePreferences(preferences: Preferences): Promise<Me> {
  return apiFetch('/api/v1/me/preferences', { method: 'PUT', body: preferences });
}

export type LoginResponse = { next: 'SIGNED_IN'; me: Me } | { next: 'TWO_STEP'; me?: undefined };

export interface TwoStepSwitchState {
  available: boolean;
  on: boolean;
}

export function fetchTwoStepSwitch(signal?: AbortSignal): Promise<TwoStepSwitchState> {
  return apiFetch('/api/v1/settings/security/two-step', signal ? { signal } : {});
}

export function setTwoStepSwitch(
  on: boolean,
  currentPassword: string,
): Promise<TwoStepSwitchState> {
  return apiFetch('/api/v1/settings/security/two-step', {
    method: 'PUT',
    body: { on, currentPassword },
  });
}

export interface TwoStepSetup {
  qrImage: string;
  manualKey: string;
}

export interface TwoStepConfirmed {
  recoveryCodes: string[];
  me: Me;
}

/**
 * Fetches the CSRF cookie; the sign-in page calls it before the first POST. Resolves to null
 * because the page runs it as a query, and TanStack Query treats an undefined result as an error.
 */
export async function fetchCsrfCookie(): Promise<null> {
  await apiFetch<undefined>('/api/v1/auth/csrf');
  return null;
}

export function login(username: string, password: string): Promise<LoginResponse> {
  return apiFetch('/api/v1/auth/login', { method: 'POST', body: { username, password } });
}

export function submitTwoStep(
  answer: { code: string } | { recoveryCode: string },
): Promise<LoginResponse> {
  return apiFetch('/api/v1/auth/two-step', { method: 'POST', body: answer });
}

export function logout(): Promise<void> {
  return apiFetch<undefined>('/api/v1/auth/logout', { method: 'POST' });
}

export function fetchMe(signal?: AbortSignal): Promise<Me> {
  return apiFetch('/api/v1/auth/me', signal ? { signal } : {});
}

export function changePassword(currentPassword: string, newPassword: string): Promise<Me> {
  return apiFetch('/api/v1/me/password', {
    method: 'POST',
    body: { currentPassword, newPassword },
  });
}

export function startTwoStepSetup(): Promise<TwoStepSetup> {
  return apiFetch('/api/v1/me/two-step/setup', { method: 'POST' });
}

export function confirmTwoStepSetup(code: string): Promise<TwoStepConfirmed> {
  return apiFetch('/api/v1/me/two-step/confirm', { method: 'POST', body: { code } });
}

/** The page a half signed-in user must finish first (01-platform §4.3), or null when fully in. */
export function requiredStepPath(me: Me): string | null {
  switch (me.stage) {
    case 'MUST_CHANGE_PASSWORD':
      return '/profile/password';
    case 'MUST_SET_UP_TWO_STEP':
      return '/profile/two-step';
    case 'FULL':
      return null;
  }
}
