import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { ChevronLeft, ChevronRight, Download, History } from 'lucide-react';
import { useState } from 'react';
import { ApiRequestError } from '@/shared/api/http';
import { formatDateTime } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Spinner } from '@/shared/ui/Spinner';
import { PageHeader } from '@/shared/ui/PageHeader';
import {
  actionLabel,
  auditQuery,
  fetchAuditChoices,
  fetchAuditPage,
  fetchChainStatus,
  type AuditFilter,
} from '../api';

function isoDay(date: Date): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' }).format(date);
}

function lastWeek(): AuditFilter {
  const today = new Date();
  const from = new Date(today.getTime() - 6 * 86_400_000);
  return {
    from: isoDay(from),
    to: isoDay(today),
    userId: '',
    action: '',
    entity: '',
    reference: '',
  };
}

function messageOf(error: unknown): string {
  return error instanceof ApiRequestError
    ? error.message
    : 'The server could not be reached. Check the network and try again.';
}

/** Audit Log (demo settings.js renderAudit): searched on the server, never edited or deleted. */
export function AuditLogPage() {
  const [filter, setFilter] = useState<AuditFilter>(lastWeek);
  const [page, setPage] = useState(0);
  const choices = useQuery({
    queryKey: ['audit', 'choices'],
    queryFn: ({ signal }) => fetchAuditChoices(signal),
  });
  const chain = useQuery({
    queryKey: ['audit', 'chain'],
    queryFn: ({ signal }) => fetchChainStatus(signal),
  });
  const rows = useQuery({
    queryKey: ['audit', 'rows', filter, page],
    queryFn: ({ signal }) => fetchAuditPage(filter, page, signal),
    placeholderData: keepPreviousData,
  });

  const change = (key: keyof AuditFilter, value: string) => {
    setFilter({ ...filter, [key]: value });
    setPage(0);
  };
  const data = rows.data;
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;

  return (
    <>
      <PageHeader
        subtitle="Every important action records who did it and when. Audit entries cannot be edited or deleted."
        actions={
          <a
            className="btn btn-secondary"
            href={`/api/v1/audit-logs?${auditQuery(filter, { format: 'csv' })}`}
            download
          >
            <Download aria-hidden="true" />
            Export CSV
          </a>
        }
      />
      {chain.data ? (
        chain.data.verified ? (
          <p className="mb-2">
            <Badge tone="success">Chain verified</Badge>
          </p>
        ) : (
          <Alert tone="danger">
            The audit chain is broken at entry {chain.data.firstBrokenId}. Someone changed the log
            outside the application; tell the owner at once.
          </Alert>
        )
      ) : null}
      <section className="card">
        <div className="toolbar">
          <div className="search">
            <input
              className="input"
              type="search"
              aria-label="Reference"
              placeholder="Reference (exact)…"
              value={filter.reference}
              onChange={(e) => {
                change('reference', e.target.value);
              }}
            />
          </div>
          <select
            className="input"
            aria-label="User"
            value={filter.userId}
            onChange={(e) => {
              change('userId', e.target.value);
            }}
          >
            <option value="">All users</option>
            {choices.data?.users.map((u) => (
              <option key={u.id} value={String(u.id)}>
                {u.fullName}
              </option>
            ))}
          </select>
          <select
            className="input"
            aria-label="Action"
            value={filter.action}
            onChange={(e) => {
              change('action', e.target.value);
            }}
          >
            <option value="">All actions</option>
            {choices.data?.actions.map((a) => (
              <option key={a} value={a}>
                {actionLabel(a)}
              </option>
            ))}
          </select>
          <select
            className="input"
            aria-label="Entity"
            value={filter.entity}
            onChange={(e) => {
              change('entity', e.target.value);
            }}
          >
            <option value="">All entities</option>
            {choices.data?.entities.map((a) => (
              <option key={a}>{a}</option>
            ))}
          </select>
          <span className="filter-label">From</span>
          <input
            type="date"
            className="input"
            aria-label="From"
            value={filter.from}
            onChange={(e) => {
              change('from', e.target.value);
            }}
          />
          <span className="filter-label">To</span>
          <input
            type="date"
            className="input"
            aria-label="To"
            value={filter.to}
            onChange={(e) => {
              change('to', e.target.value);
            }}
          />
        </div>
        {rows.isError ? <Alert tone="danger">{messageOf(rows.error)}</Alert> : null}
        {data && data.rows.length ? (
          <>
            <div className="table-scroll">
              <table className="table dense">
                <thead>
                  <tr>
                    <th>Audit ID</th>
                    <th>Timestamp</th>
                    <th>User</th>
                    <th>Action</th>
                    <th>Entity</th>
                    <th>Reference</th>
                    <th>Details</th>
                  </tr>
                </thead>
                <tbody>
                  {data.rows.map((r) => (
                    <tr key={r.id}>
                      <td className="mono">{r.id}</td>
                      <td>{formatDateTime(r.at)}</td>
                      <td>{r.fullName ?? '—'}</td>
                      <td>
                        <span className="tag tag-neutral">{r.action.replace(/_/g, ' ')}</span>
                      </td>
                      <td>{r.entity}</td>
                      <td className="mono">{r.entityId ?? ''}</td>
                      <td>
                        <span className="cell-sub">
                          {[r.details, r.ip ? `IP ${r.ip}` : null, r.workstation]
                            .filter(Boolean)
                            .join(' · ')}
                        </span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="toolbar">
              <span className="muted small">
                {data.total} entries · page {data.page + 1} of {pages}
              </span>
              <span className="spacer" />
              <Button
                size="sm"
                disabled={page === 0}
                aria-label="Previous page"
                onClick={() => {
                  setPage(page - 1);
                }}
              >
                <ChevronLeft aria-hidden="true" />
              </Button>
              <Button
                size="sm"
                disabled={page + 1 >= pages}
                aria-label="Next page"
                onClick={() => {
                  setPage(page + 1);
                }}
              >
                <ChevronRight aria-hidden="true" />
              </Button>
            </div>
          </>
        ) : data ? (
          <EmptyState icon={History} title="No audit entries" />
        ) : rows.isError ? null : (
          <Spinner dark />
        )}
      </section>
    </>
  );
}
