import { useQuery } from '@tanstack/react-query';
import { Download, Timer } from 'lucide-react';
import { useState } from 'react';
import { formatRupees } from '@/shared/lib/format';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { fetchRegister, SHIFT_LABEL, SHIFTS_KEY, type ShiftRow } from '../api';
import { ShiftTable } from './ShiftTable';

type Tab = 'all' | 'open' | 'pending' | 'var';

const ymd = (d: Date) =>
  `${String(d.getFullYear())}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

const csvCell = (v: string | number | null) => `"${String(v ?? '').replaceAll('"', '""')}"`;

function exportCsv(rows: ShiftRow[]) {
  const head = [
    'Shift',
    'Started',
    'Cashier',
    'Opening',
    'Expected cash',
    'Counted',
    'Difference',
    'Handed to',
    'Status',
  ];
  const lines = rows.map((s) =>
    [
      s.shiftNo,
      s.startedAt,
      s.userName,
      s.openingFloat,
      s.expectedCash,
      s.countedCash,
      s.difference,
      s.handoverToName,
      SHIFT_LABEL[s.status],
    ]
      .map(csvCell)
      .join(','),
  );
  const url = URL.createObjectURL(
    new Blob([[head.join(','), ...lines].join('\n')], { type: 'text/csv' }),
  );
  const a = document.createElement('a');
  a.href = url;
  a.download = `shift-register-${ymd(new Date())}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

/** Shift Register (demo shifts.js renderRegister): the owner's view of every drawer. */
export function ShiftRegisterPage() {
  const [range] = useState(() => {
    const to = new Date();
    return { from: ymd(new Date(to.getTime() - 6 * 86_400_000)), to: ymd(to) };
  });
  const [tab, setTab] = useState<Tab>('all');
  const query = useQuery({
    queryKey: [...SHIFTS_KEY, 'register', range.from, range.to],
    queryFn: () => fetchRegister(range.from, range.to),
  });
  const reg = query.data;
  const all = reg?.rows ?? [];
  const pick = (t: Tab) =>
    all.filter(
      (s) =>
        t === 'all' ||
        (t === 'open' && s.status === 'OPEN') ||
        (t === 'pending' && s.status === 'HANDOVER_PENDING') ||
        (t === 'var' && !!s.difference),
    );
  const rows = pick(tab);

  return (
    <>
      <PageHeader
        subtitle="Every cash drawer opened and closed across Pharmacy and Main Counter — with cash counts, variance, and handover proof."
        actions={
          <Button
            variant="secondary"
            onClick={() => {
              exportCsv(rows);
            }}
          >
            <Download aria-hidden="true" />
            Export CSV
          </Button>
        }
      />
      <section className="inv-zones" aria-label="Shift register overview">
        <ZoneCard
          icon="closing"
          tone="info"
          label="Shifts in Progress"
          value={reg?.open ?? 0}
          sub="Active cashiers"
          active={tab === 'open'}
          onSelect={() => {
            setTab('open');
          }}
        />
        <ZoneCard
          icon="inTransit"
          tone="warn"
          label="Handover Pending"
          value={reg?.handoverPending ?? 0}
          sub="Waiting acceptance"
          active={tab === 'pending'}
          onSelect={() => {
            setTab('pending');
          }}
        />
        <ZoneCard
          icon="cashNote"
          tone={reg?.shortShiftsLastWeek ? 'danger' : 'ok'}
          label="Cash Short (7 days)"
          value={formatRupees(reg?.shortLastWeek ?? 0)}
          sub={`${String(reg?.shortShiftsLastWeek ?? 0)} shift(s) with variance`}
          active={tab === 'var'}
          onSelect={() => {
            setTab('var');
          }}
        />
        <ZoneCard
          icon="alerts"
          tone={reg?.outsideCount ? 'danger' : 'ok'}
          label="Outside Shift Payments"
          value={reg?.outsideCount ?? 0}
          sub={reg?.outsideCount ? formatRupees(reg.outsideAmount) : 'All inside open shifts'}
        />
      </section>
      <section className="inv-workbench card">
        <div className="inv-seg-header">
          <div className="inv-seg-tabs" role="tablist" aria-label="Shift status">
            {(
              [
                ['all', 'All shifts'],
                ['open', 'In progress'],
                ['pending', 'Handover pending'],
                ['var', 'With difference'],
              ] as const
            ).map(([id, label]) => (
              <button
                key={id}
                type="button"
                role="tab"
                aria-selected={tab === id}
                className={tab === id ? 'inv-seg-tab active' : 'inv-seg-tab'}
                onClick={() => {
                  setTab(id);
                }}
              >
                {label} <span className="inv-cnt">{pick(id).length}</span>
              </button>
            ))}
          </div>
        </div>
        {!reg ? (
          <Spinner dark />
        ) : rows.length ? (
          <ShiftTable rows={rows} showCashier />
        ) : (
          <EmptyState icon={Timer} title="No shifts here" />
        )}
      </section>
    </>
  );
}
