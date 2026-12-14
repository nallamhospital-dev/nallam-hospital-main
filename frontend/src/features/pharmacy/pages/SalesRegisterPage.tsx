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
import {
  fetchSales,
  PHARMACY_KEY,
  STATUS_LABEL,
  STATUS_TONE,
  ymd,
  type SaleRow,
  type SaleStatus,
} from '../api';

/** Pharmacy Bills (demo pharmacy.js bills): every sale, searchable, one click to open or reprint. */
export function SalesRegisterPage() {
  const navigate = useNavigate();
  const { data: me } = useCurrentUser();
  const [from, setFrom] = useState(() => ymd(new Date(Date.now() - 6 * 86_400_000)));
  const [to, setTo] = useState(() => ymd(new Date()));
  const [q, setQ] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const needle = useDebouncedValue(q, 300);
  const query = useQuery({
    queryKey: [...PHARMACY_KEY, 'register', from, to, needle, status, page],
    queryFn: () => fetchSales({ from, to, q: needle, status, page }),
    placeholderData: keepPreviousData,
  });
  const data = query.data;
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  const set = (fn: (v: string) => void) => (v: string) => {
    fn(v);
    setPage(0);
  };
  return (
    <>
      <PageHeader
        subtitle="Every pharmacy bill. Search by bill number, customer name, Patient ID or mobile."
        actions={
          hasPermission(me, 'pharmacy.bill') ? (
            <Link className="btn btn-primary" to="/pharmacy/bill">
              <Plus aria-hidden="true" />
              New sale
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
              placeholder="Bill no, customer, Patient ID or mobile…"
              value={q}
              onChange={(e) => {
                set(setQ)(e.target.value);
              }}
            />
          </div>
          <input
            className="input"
            type="date"
            aria-label="From"
            value={from}
            onChange={(e) => {
              set(setFrom)(e.target.value);
            }}
          />
          <input
            className="input"
            type="date"
            aria-label="To"
            value={to}
            onChange={(e) => {
              set(setTo)(e.target.value);
            }}
          />
          <select
            className="input"
            aria-label="Status"
            value={status}
            onChange={(e) => {
              set(setStatus)(e.target.value);
            }}
          >
            <option value="">All statuses</option>
            {(Object.keys(STATUS_LABEL) as SaleStatus[]).map((s) => (
              <option key={s} value={s}>
                {STATUS_LABEL[s]}
              </option>
            ))}
          </select>
        </div>
        {!data ? (
          <Spinner dark />
        ) : data.rows.length ? (
          <SaleTable
            rows={data.rows}
            onOpen={(r) => {
              void navigate(`/pharmacy/bills/${String(r.id)}`);
            }}
          />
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

export function SaleTable({ rows, onOpen }: { rows: SaleRow[]; onOpen: (r: SaleRow) => void }) {
  return (
    <div className="table-scroll">
      <table className="table">
        <thead>
          <tr>
            <th>Bill No</th>
            <th>Date</th>
            <th>Customer</th>
            <th>Type</th>
            <th className="ta-right">Total</th>
            <th className="ta-right">Paid</th>
            <th className="ta-right">Refunded</th>
            <th>Status</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r) => (
            <tr
              key={r.id}
              className="clickable"
              onClick={() => {
                onOpen(r);
              }}
            >
              <td className="mono strong">{r.billNo}</td>
              <td className="small">{formatDateTime(r.createdAt)}</td>
              <td>{r.customer}</td>
              <td>{r.channel === 'PRESCRIPTION' ? 'Prescription' : 'Counter'}</td>
              <td className="ta-right">{formatRupees(r.total)}</td>
              <td className="ta-right">{formatRupees(r.paid)}</td>
              <td className="ta-right">{r.refunded ? formatRupees(r.refunded) : ''}</td>
              <td>
                <Badge tone={STATUS_TONE[r.status]}>{STATUS_LABEL[r.status]}</Badge>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
