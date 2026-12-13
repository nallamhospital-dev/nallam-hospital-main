import { useQuery } from '@tanstack/react-query';
import { ClipboardList, Plus } from 'lucide-react';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { Badge } from '@/shared/ui/Badge';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { BILLS_KEY, fetchDesk, STATUS_LABEL, STATUS_TONE, type BillRow } from '../api';

type Tab = 'collect' | 'refund' | 'waiting';

const IN_TAB: Record<Tab, (b: BillRow) => boolean> = {
  collect: (b) => b.status === 'UNPAID' || b.status === 'PARTIALLY_PAID',
  refund: (b) => b.status === 'REFUND_DUE',
  waiting: (b) => b.status === 'DISCOUNT_PENDING' || b.status === 'CANCEL_PENDING',
};

/** Billing Desk (demo billing-desk.js): one queue per job, one action per row. */
export function BillingDeskPage() {
  const navigate = useNavigate();
  const [tab, setTab] = useState<Tab>('collect');
  const query = useQuery({ queryKey: [...BILLS_KEY, 'desk'], queryFn: fetchDesk });
  const all = query.data ?? [];
  const count = (t: Tab) => all.filter(IN_TAB[t]).length;
  const rows = all.filter(IN_TAB[tab]);
  const due = all.filter(IN_TAB.collect).reduce((t, b) => t + b.balance, 0);
  return (
    <>
      <PageHeader
        subtitle="Everything waiting at the counter: balances to collect, approved refunds to pay back, and bills waiting for a decision."
        actions={
          <Link className="btn btn-primary" to="/billing/new">
            <Plus aria-hidden="true" />
            New bill
          </Link>
        }
      />
      <section className="inv-zones" aria-label="Billing desk">
        <ZoneCard
          icon="cashNote"
          tone="warn"
          label="To Collect"
          value={count('collect')}
          sub={`${formatRupees(due)} due`}
          active={tab === 'collect'}
          onSelect={() => {
            setTab('collect');
          }}
        />
        <ZoneCard
          icon="posCart"
          tone="danger"
          label="Refunds to Pay"
          value={count('refund')}
          sub="Approved, waiting at the counter"
          active={tab === 'refund'}
          onSelect={() => {
            setTab('refund');
          }}
        />
        <ZoneCard
          icon="requests"
          tone="info"
          label="Waiting Decision"
          value={count('waiting')}
          sub="Discount or cancellation"
          active={tab === 'waiting'}
          onSelect={() => {
            setTab('waiting');
          }}
        />
      </section>
      <section className="inv-workbench card">
        {!query.data ? (
          <Spinner dark />
        ) : rows.length ? (
          <div className="table-scroll">
            <table className="table">
              <thead>
                <tr>
                  <th>Bill No</th>
                  <th>Patient</th>
                  <th className="ta-right">Payable</th>
                  <th className="ta-right">Paid</th>
                  <th className="ta-right">Balance</th>
                  <th>Status</th>
                  <th>Billed</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((b) => (
                  <tr
                    key={b.id}
                    className="clickable"
                    onClick={() => {
                      void navigate(`/billing/bills/${String(b.id)}`);
                    }}
                  >
                    <td className="mono strong">{b.billNo}</td>
                    <td>
                      <div className="cell-main">{b.patientName}</div>
                      <div className="cell-sub">{b.patientUhid}</div>
                    </td>
                    <td className="ta-right">{formatRupees(b.payable)}</td>
                    <td className="ta-right">{formatRupees(b.paid)}</td>
                    <td className="ta-right strong">{formatRupees(b.balance)}</td>
                    <td>
                      <Badge tone={STATUS_TONE[b.status]}>{STATUS_LABEL[b.status]}</Badge>
                    </td>
                    <td className="small">
                      {formatDateTime(b.createdAt)}
                      <div className="cell-sub">{b.createdBy}</div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={ClipboardList} title="Nothing waiting here" />
        )}
      </section>
    </>
  );
}
