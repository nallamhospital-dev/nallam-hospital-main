import { useQuery } from '@tanstack/react-query';
import { BRANDING_KEY, fetchBranding } from '@/shared/api/branding';
import { HOSPITAL } from '@/shared/lib/hospital';

export interface Branding {
  name: string;
  city: string;
  tagline: string;
  bannerTitle: string;
  bannerSubtitle: string;
}

/**
 * The hospital's name and banner as the Owner set them. Until the server answers (or if it cannot),
 * the shipped defaults show, so the sign-in page never waits on this.
 */
export function useBranding(): Branding {
  const { data } = useQuery({
    queryKey: BRANDING_KEY,
    queryFn: ({ signal }) => fetchBranding(signal),
    staleTime: 5 * 60_000,
    retry: false,
  });
  const pick = (key: string, fallback: string) => {
    const value = data?.[key];
    return value && value.length > 0 ? value : fallback;
  };
  return {
    name: pick('hospital.name', HOSPITAL.name),
    city: pick('hospital.city', HOSPITAL.city),
    tagline: pick('hospital.tagline', HOSPITAL.bannerTitle),
    bannerTitle: pick('hospital.bannerTitle', HOSPITAL.bannerTitle),
    bannerSubtitle: pick('hospital.bannerSubtitle', HOSPITAL.bannerSubtitle),
  };
}
