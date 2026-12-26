import { useQuery } from '@tanstack/react-query';
import { fetchPatientBills, STATUS_LABEL as BILL_STATUS } from '@/features/billing/api';
import { fetchPatientVisits, STATUS_LABEL as VISIT_STATUS } from '@/features/op/api';
import { fetchPatientSales } from '@/features/pharmacy/api';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { formatRupees } from '@/shared/lib/format';
import { PATIENTS_KEY } from './api';

export interface HistoryEvent {
  key: string;
  kind: 'visit' | 'bill' | 'sale';
  at: string;
  title: string;
  detail: string;
  to: string;
}

/**
 * What the patient profile tells about visits and bills. Each module answers for its own records and
 * checks its own responsibility, so a person sees here only what they may open anyway.
 */
export function usePatientHistory(patientId: string) {
  const { data: me } = useCurrentUser();
  const may = (...codes: string[]) => codes.some((c) => hasPermission(me, c));
  const seesVisits = may('op.view');
  const seesBills = may('hbill.view', 'billing.view');
  const seesSales = may('pharmacy.bill', 'pharmacy.history');
  const id = Number(patientId);
  const key = [...PATIENTS_KEY, patientId, 'history'];
  const visits = useQuery({
    queryKey: [...key, 'visits'],
    queryFn: () => fetchPatientVisits(id),
    enabled: seesVisits,
  });
  const bills = useQuery({
    queryKey: [...key, 'bills'],
    queryFn: () => fetchPatientBills(id),
    enabled: seesBills,
  });
  const sales = useQuery({
    queryKey: [...key, 'sales'],
    queryFn: () => fetchPatientSales(id),
    enabled: seesSales,
  });
  const events: HistoryEvent[] = [
    ...(visits.data ?? []).map((v) => ({
      key: `v${String(v.id)}`,
      kind: 'visit' as const,
      at: v.createdAt,
      title: `OP visit ${v.token}`,
      detail: `${v.doctorName} · ${VISIT_STATUS[v.status]}`,
      to: `/op/visits/${String(v.id)}`,
    })),
    ...(bills.data?.latest ?? []).map((b) => ({
      key: `b${String(b.id)}`,
      kind: 'bill' as const,
      at: b.createdAt,
      title: `Bill ${b.billNo}`,
      detail: `${formatRupees(b.payable)} · ${BILL_STATUS[b.status]}`,
      to: `/billing/bills/${String(b.id)}`,
    })),
    ...(sales.data?.latest ?? []).map((s) => ({
      key: `s${String(s.id)}`,
      kind: 'sale' as const,
      at: s.createdAt,
      title: `Pharmacy bill ${s.billNo}`,
      detail: `${formatRupees(s.total)} · ${BILL_STATUS[s.status]}`,
      to: `/pharmacy/bills/${String(s.id)}`,
    })),
  ].sort((a, b) => b.at.localeCompare(a.at));
  const money = [bills.data, sales.data].filter((x) => x !== undefined);
  const sum = (of: 'billed' | 'balance') =>
    money.length ? money.reduce((t, m) => t + m[of], 0) : null;
  return {
    seesBills,
    seesSales,
    seesVisits,
    pharmacyBills: sales.data?.count ?? null,
    billed: sum('billed'),
    balance: sum('balance'),
    lastVisit: visits.data?.find((v) => v.status !== 'CANCELLED') ?? null,
    visitsLoaded: visits.data !== undefined,
    failed: visits.isError || bills.isError || sales.isError,
    loading: visits.isLoading || bills.isLoading || sales.isLoading,
    events,
  };
}
