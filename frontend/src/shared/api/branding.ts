import { apiFetch } from '@/shared/api/http';

/** The public hospital name and sign-in banner (Settings → Hospital), readable before sign-in. */
export type BrandingValues = Partial<Record<string, string>>;

export const BRANDING_KEY = ['branding'] as const;

export function fetchBranding(signal?: AbortSignal): Promise<BrandingValues> {
  return apiFetch('/api/v1/settings/branding', signal ? { signal } : {});
}
