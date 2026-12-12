import { useQuery } from '@tanstack/react-query';
import { apiFetch } from '@/shared/api/http';
import { HOSPITAL } from '@/shared/lib/hospital';

export type PrintProfile = Record<string, string>;

export const PRINT_PROFILE_KEY = ['print-profile'] as const;

export const fetchPrintProfile = () => apiFetch<PrintProfile>('/api/v1/print-profile');

/**
 * The hospital's details and print wording from Settings (D-044). Cached for the session, so a
 * counter printing bill after bill never waits on it.
 */
export function usePrintProfile() {
  const { data } = useQuery({
    queryKey: PRINT_PROFILE_KEY,
    queryFn: fetchPrintProfile,
    staleTime: 10 * 60_000,
  });
  const get = (key: string, fallback = '') => {
    const v = data?.[key];
    return v && v.length > 0 ? v : fallback;
  };
  return {
    ready: data !== undefined,
    name: get('hospital.name', HOSPITAL.name),
    address: [get('hospital.address'), get('hospital.city', HOSPITAL.city)]
      .filter(Boolean)
      .join(', '),
    phone: get('hospital.phone'),
    email: get('print.email'),
    gstin: get('hospital.gstin'),
    drugLicence: get('hospital.drugLicence'),
    gstNote: get('print.gstNote'),
    receiptNote: get('print.receiptNote'),
    footerNote: get('print.footerNote'),
  };
}
