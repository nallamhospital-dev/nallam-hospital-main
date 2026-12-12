import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { FileX, Plus, Search } from 'lucide-react';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { BILLS_KEY, fetchRegister, STATUS_LABEL, STATUS_TONE, type BillStatus } from '../api';

const ymd = (d: Date) =>
  `${String(d.getFullYear())}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

/** Bill Register (demo billing-register.js): every bill, searchable, one click to open or reprint. */
export function BillRegisterPage() {
  const navigate = useNavigate();
  const { data: me } = useCurrentUser();
  const [from, setFrom] = useState(() => ymd(new Date(Date.now() - 6 * 86_400_000)));
  const [to, setTo] = useState(() => ymd(new Date()));
  const [q, setQ] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const needle = useDebouncedValue(q, 300);
  const query = useQuery({
    queryKey: [...BILLS_KEY, 'register', from, to, needle, status, page],
    queryFn: () => fetchRegister({ from, to, q: needle, status, page }),
    placeholderData: keepPreviousData,
  });
  const data = query.data;
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  return (
    <>
      <PageHeader
        subtitle="Every hospital bill with its payments and refunds. Search by bill number, patient name, Patient ID or mobile."
        actions={
          ['hbill.create', 'billing.walkin'].some((c) => hasPermission(me, c)) ? (
            <Link className="btn btn-primary" to="/billing/new">
              <Plus aria-hidden="true" />
              New bill
            </Link>
          ) : null
        }
      />
      <section className="inv-workbench card">
        <div className="toolbar inv-toolbar">
          <div className="search">
            <Search aria-hidden="true" />
            <input
              className="input"
              type="search"
              aria-label="Search bills"
              placeholder="Bill no, patient name, Patient ID or mobile…"
              value={q}
              onChange={(e) => {
                setQ(e.target.value);
                setPage(0);
              }}
            />
          </div>
          <input
            className="input"
            type="date"
            aria-label="From"
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              setPage(0);
            }}
          />
          <input
            className="input"
            type="date"
            aria-label="To"
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
              setPage(0);
            }}
          />
          <select
            className="input"
            aria-label="Status"
            value={status}
            onChange={(e) => {
              setStatus(e.target.value);
              setPage(0);
            }}
          >
            <option value="">All statuses</option>
            {(Object.keys(STATUS_LABEL) as BillStatus[]).map((s) => (
              <option key={s} value={s}>
                {STATUS_LABEL[s]}
              </option>
            ))}
          </select>
        </div>
        {!data ? (
          <Spinner dark />
        ) : data.rows.length ? (
          <div className="table-scroll">
            <table className="table">
              <thead>
                <tr>
                  <th>Bill No</th>
                  <th>Date</th>
                  <th>Patient</th>
                  <th className="ta-right">Payable</th>
                  <th className="ta-right">Paid</th>
                  <th className="ta-right">Balance</th>
                  <th>Status</th>
                  <th>By</th>
                </tr>
              </thead>
              <tbody>
                {data.rows.map((r) => (
                  <tr
                    key={r.id}
                    className="clickable"
                    onClick={() => {
                      void navigate(`/billing/bills/${String(r.id)}`);
                    }}
                  >
                    <td className="mono strong">{r.billNo}</td>
                    <td className="small">{formatDateTime(r.createdAt)}</td>
                    <td>
                      <div className="cell-main">{r.patientName}</div>
                      <div className="cell-sub">
                        {r.patientUhid} · {r.patientMobile}
                      </div>
                    </td>
                    <td className="ta-right">{formatRupees(r.payable)}</td>
                    <td className="ta-right">{formatRupees(r.paid)}</td>
                    <td className="ta-right">{formatRupees(r.balance)}</td>
                    <td>
                      <Badge tone={STATUS_TONE[r.status]}>{STATUS_LABEL[r.status]}</Badge>
                    </td>
                    <td className="small">{r.createdBy}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={FileX} title="No bills in this range" />
        )}
        {data && pages > 1 ? (
          <div className="row-between mt-1">
            <span className="muted small">
              {data.total} bills · page {page + 1} of {pages}
            </span>
            <div className="row">
              <Button
                variant="ghost"
                size="sm"
                disabled={page === 0}
                onClick={() => {
                  setPage((p) => p - 1);
                }}
              >
                Previous
              </Button>
              <Button
                variant="ghost"
                size="sm"
                disabled={page + 1 >= pages}
                onClick={() => {
                  setPage((p) => p + 1);
                }}
              >
                Next
              </Button>
            </div>
          </div>
        ) : null}
      </section>
    </>
  );
}
