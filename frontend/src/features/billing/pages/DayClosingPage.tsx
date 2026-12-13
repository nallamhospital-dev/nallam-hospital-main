import { useQuery } from '@tanstack/react-query';
import { Printer } from 'lucide-react';
import { useState } from 'react';
import { ApiRequestError } from '@/shared/api/http';
import { formatDate, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { fetchCollections, type ReportLine } from '../api';

const ymd = (d: Date) =>
  `${String(d.getFullYear())}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

function Lines({ title, lines }: { title: string; lines: ReportLine[] }) {
  return (
    <section className="card">
      <header className="card-head">
        <h2>{title}</h2>
      </header>
      <div className="card-body">
        <table className="table dense">
          <thead>
            <tr>
              <th />
              <th className="ta-right">Collected</th>
              <th className="ta-right">Refunded</th>
              <th className="ta-right">Net</th>
              <th className="ta-right">Receipts</th>
            </tr>
          </thead>
          <tbody>
            {lines.length ? (
              lines.map((l) => (
                <tr key={l.key}>
                  <td className="strong">{l.label}</td>
                  <td className="ta-right">{formatRupees(l.amounts.in)}</td>
                  <td className="ta-right">
                    {l.amounts.out ? `−${formatRupees(l.amounts.out)}` : '—'}
                  </td>
                  <td className="ta-right strong">{formatRupees(l.amounts.net)}</td>
                  <td className="ta-right">{l.amounts.receipts}</td>
                </tr>
              ))
            ) : (
              <tr>
                <td colSpan={5} className="muted">
                  No money in this period
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </section>
  );
}

/**
 * Day Closing and collections (K07 §11): a read-only view over receipts and bills. The cash
 * itself is counted and handed over in My Shift; the owner sees every cashier here.
 */
export function DayClosingPage() {
  const [from, setFrom] = useState(() => ymd(new Date()));
  const [to, setTo] = useState(() => ymd(new Date()));
  const query = useQuery({
    queryKey: ['reports', 'collections', from, to],
    queryFn: () => fetchCollections(from, to),
  });
  const r = query.data;
  return (
    <>
      <PageHeader
        subtitle="Money received and paid back, by mode, counter, source and cashier, with the bills of the same days."
        actions={
          <Button
            variant="secondary"
            onClick={() => {
              window.print();
            }}
          >
            <Printer aria-hidden="true" />
            Print
          </Button>
        }
      />
      <div className="toolbar inv-toolbar no-print">
        <input
          className="input"
          type="date"
          aria-label="From"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
          }}
        />
        <input
          className="input"
          type="date"
          aria-label="To"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
          }}
        />
      </div>
      {query.isError ? (
        <Alert tone="danger">
          {query.error instanceof ApiRequestError
            ? query.error.message
            : 'Could not load the report.'}
        </Alert>
      ) : null}
      {!r ? (
        query.isError ? null : (
          <Spinner dark />
        )
      ) : (
        <>
          {!r.everyone ? (
            <Alert tone="info">Showing your own receipts and bills only.</Alert>
          ) : null}
          <section className="inv-zones" aria-label="Collections overview">
            <ZoneCard
              icon="cashNote"
              tone="teal"
              label="Net Collected"
              value={formatRupees(r.total.net)}
              sub={`${String(r.total.receipts)} receipts`}
            />
            <ZoneCard
              icon="posCart"
              tone="danger"
              label="Refunded"
              value={formatRupees(r.total.out)}
              sub="Paid back"
            />
            <ZoneCard
              icon="analytics"
              tone="navy"
              label="Bills"
              value={r.bills.bills}
              sub={`${formatRupees(r.bills.payable)} payable · ${String(r.bills.cancelled)} cancelled`}
            />
            <ZoneCard
              icon="alerts"
              tone="warn"
              label="Outstanding"
              value={formatRupees(r.bills.outstanding)}
              sub={`${String(r.bills.onCredit)} on credit · discounts ${formatRupees(r.bills.discount)}`}
            />
          </section>
          <div className="grid grid-2">
            <Lines title="By mode" lines={r.byMode} />
            <Lines title="By counter" lines={r.byCounter} />
            <Lines title="By source" lines={r.bySource} />
            <Lines title="By cashier" lines={r.byCashier} />
          </div>
          {r.byDay.length > 1 ? (
            <section className="card mt-2">
              <header className="card-head">
                <h2>Day by day</h2>
              </header>
              <div className="card-body">
                <table className="table dense">
                  <thead>
                    <tr>
                      <th>Day</th>
                      <th className="ta-right">Collected</th>
                      <th className="ta-right">Refunded</th>
                      <th className="ta-right">Net</th>
                    </tr>
                  </thead>
                  <tbody>
                    {r.byDay.map((d) => (
                      <tr key={d.day}>
                        <td>{formatDate(d.day)}</td>
                        <td className="ta-right">{formatRupees(d.total.in)}</td>
                        <td className="ta-right">{formatRupees(d.total.out)}</td>
                        <td className="ta-right strong">{formatRupees(d.total.net)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          ) : null}
        </>
      )}
    </>
  );
}
