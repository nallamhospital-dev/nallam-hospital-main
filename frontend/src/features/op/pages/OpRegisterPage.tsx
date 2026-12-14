import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { Search, Users } from 'lucide-react';
import { useState } from 'react';
import { useNavigate } from 'react-router';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  fetchRegister,
  OP_KEY,
  STATUS_LABEL,
  STATUS_TONE,
  TYPE_LABEL,
  type VisitStatus,
  type VisitType,
} from '../api';

const ymd = (d: Date) =>
  `${String(d.getFullYear())}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

/** OP Register (demo op.js visits): every visit, searchable by token, patient or mobile. */
export function OpRegisterPage() {
  const navigate = useNavigate();
  const [from, setFrom] = useState(() => ymd(new Date(Date.now() - 6 * 86_400_000)));
  const [to, setTo] = useState(() => ymd(new Date()));
  const [q, setQ] = useState('');
  const [status, setStatus] = useState('');
  const [visitType, setVisitType] = useState('');
  const [page, setPage] = useState(0);
  const needle = useDebouncedValue(q, 300);
  const query = useQuery({
    queryKey: [...OP_KEY, 'register', from, to, needle, status, visitType, page],
    queryFn: () => fetchRegister({ from, to, q: needle, status, visitType, page }),
    placeholderData: keepPreviousData,
  });
  const data = query.data;
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  const filter = (set: (v: string) => void) => (v: string) => {
    set(v);
    setPage(0);
  };
  return (
    <>
      <PageHeader subtitle="Every outpatient visit. Search by token, patient name, Patient ID or mobile." />
      <section className="inv-workbench card">
        <div className="toolbar inv-toolbar">
          <div className="search">
            <Search aria-hidden="true" />
            <input
              className="input"
              type="search"
              aria-label="Search visits"
              placeholder="Token, patient name, Patient ID or mobile…"
              value={q}
              onChange={(e) => {
                filter(setQ)(e.target.value);
              }}
            />
          </div>
          <input
            className="input"
            type="date"
            aria-label="From"
            value={from}
            onChange={(e) => {
              filter(setFrom)(e.target.value);
            }}
          />
          <input
            className="input"
            type="date"
            aria-label="To"
            value={to}
            onChange={(e) => {
              filter(setTo)(e.target.value);
            }}
          />
          <select
            className="input"
            aria-label="Status"
            value={status}
            onChange={(e) => {
              filter(setStatus)(e.target.value);
            }}
          >
            <option value="">All statuses</option>
            {(Object.keys(STATUS_LABEL) as VisitStatus[]).map((s) => (
              <option key={s} value={s}>
                {STATUS_LABEL[s]}
              </option>
            ))}
          </select>
          <select
            className="input"
            aria-label="Visit type"
            value={visitType}
            onChange={(e) => {
              filter(setVisitType)(e.target.value);
            }}
          >
            <option value="">All types</option>
            {(Object.keys(TYPE_LABEL) as VisitType[]).map((s) => (
              <option key={s} value={s}>
                {TYPE_LABEL[s]}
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
                  <th>Token</th>
                  <th>Date</th>
                  <th>Patient</th>
                  <th>Doctor</th>
                  <th>Type</th>
                  <th className="ta-right">Fee</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {data.rows.map((v) => (
                  <tr
                    key={v.id}
                    className="clickable"
                    onClick={() => {
                      void navigate(`/op/visits/${String(v.id)}`);
                    }}
                  >
                    <td className="mono strong">{v.token}</td>
                    <td className="small">{formatDateTime(v.createdAt)}</td>
                    <td>
                      <div className="cell-main">{v.patientName}</div>
                      <div className="cell-sub">
                        {v.uhid} · {v.mobile}
                      </div>
                    </td>
                    <td>
                      <div className="cell-main">{v.doctorName}</div>
                      <div className="cell-sub">{v.departmentName}</div>
                    </td>
                    <td>{TYPE_LABEL[v.visitType]}</td>
                    <td className="ta-right">{v.fee > 0 ? formatRupees(v.fee) : 'Free'}</td>
                    <td>
                      <Badge tone={STATUS_TONE[v.status]}>{STATUS_LABEL[v.status]}</Badge>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={Users} title="No visits in this range" />
        )}
        {data && pages > 1 ? (
          <div className="row-between mt-1">
            <span className="muted small">
              {data.total} visits · page {page + 1} of {pages}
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
