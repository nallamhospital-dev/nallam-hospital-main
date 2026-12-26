import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { useState } from 'react';
import { errorText } from '@/shared/lib/errorText';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { categoryLabel, fetchReconciliation, SERVICES_KEY, ymd } from '../api';

const DASH = '—';

/**
 * Services: Requested vs Billed vs Done (demo renderRecon, K08 §1). "Advised but never billed" and
 * "paid but never done" are the leaks the owner looks for.
 */
export function ServiceReconciliationPage() {
  const [from, setFrom] = useState(() => ymd(new Date(Date.now() - 6 * 86_400_000)));
  const [to, setTo] = useState(() => ymd(new Date()));
  const report = useQuery({
    queryKey: [...SERVICES_KEY, 'reconciliation', from, to],
    queryFn: () => fetchReconciliation(from, to),
    enabled: Boolean(from && to),
  });
  return (
    <>
      <PageHeader subtitle="Every service a doctor advises should be billed, and every billed service should be done. Spot gaps or unbilled bedside procedures." />
      <section className="inv-workbench card">
        <div className="toolbar inv-toolbar">
          <label className="filter-label">
            From{' '}
            <input
              type="date"
              className="input"
              value={from}
              onChange={(e) => {
                setFrom(e.target.value);
              }}
            />
          </label>
          <label className="filter-label">
            To{' '}
            <input
              type="date"
              className="input"
              value={to}
              onChange={(e) => {
                setTo(e.target.value);
              }}
            />
          </label>
        </div>
        {report.error ? (
          <Alert tone="danger">
            {errorText(report.error, 'Could not load the reconciliation.')}
          </Alert>
        ) : !report.data ? (
          <Spinner dark />
        ) : (
          <>
            <div className="table-scroll">
              <table className="table">
                <thead>
                  <tr>
                    <th>Department</th>
                    <th className="ta-right">Requested / ordered</th>
                    <th className="ta-right">Not billed</th>
                    <th className="ta-right">Billed</th>
                    <th className="ta-right">Paid / approved</th>
                    <th className="ta-right">Completed</th>
                    <th className="ta-right">Still to do</th>
                    <th className="ta-right">Billed value</th>
                  </tr>
                </thead>
                <tbody>
                  {report.data.rows.length ? (
                    report.data.rows.map((r) => (
                      <tr key={r.category}>
                        <td>
                          <strong>{categoryLabel(r.category)}</strong>
                        </td>
                        <td className="ta-right mono">{r.requested}</td>
                        <td className={`ta-right mono${r.notBilled ? ' text-danger strong' : ''}`}>
                          {r.notBilled || DASH}
                        </td>
                        <td className="ta-right mono">{r.billed}</td>
                        <td className="ta-right mono">{r.cleared}</td>
                        <td className="ta-right mono">{r.completed}</td>
                        <td className={`ta-right mono${r.pending ? ' text-warning strong' : ''}`}>
                          {r.pending || DASH}
                        </td>
                        <td className="ta-right mono">{formatRupees(r.value)}</td>
                      </tr>
                    ))
                  ) : (
                    <tr>
                      <td colSpan={8}>
                        <span className="muted small">No services or tests in this period.</span>
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
            {report.data.unbilled.length ? (
              <div className="card-pad">
                <div className="section-title">Advised but not billed</div>
                <div className="todo-list">
                  {report.data.unbilled.map((i) => (
                    <Link
                      className="todo"
                      to={`/billing/new?patient=${String(i.patientId)}`}
                      key={i.id}
                    >
                      <span className="todo-txt">
                        <strong>
                          {i.name} — {i.patientName}
                        </strong>
                        <small>
                          {i.doctor ?? ''} · {formatDateTime(i.orderedAt)} · by {i.orderedBy}
                        </small>
                      </span>
                      <span className="btn btn-secondary btn-sm">Bill now</span>
                    </Link>
                  ))}
                </div>
              </div>
            ) : null}
          </>
        )}
      </section>
    </>
  );
}
