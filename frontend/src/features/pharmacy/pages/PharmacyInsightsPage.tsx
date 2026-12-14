import { useQuery } from '@tanstack/react-query';
import { IndianRupee, Receipt, TrendingUp, UserRound } from 'lucide-react';
import { useState } from 'react';
import { formatDate, formatRupees } from '@/shared/lib/format';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchInsights, PHARMACY_KEY, ymd } from '../api';

/** Sales Insights (demo pharmacy.js dashboard): sales, cost and margin, net of returns. */
export function PharmacyInsightsPage() {
  const [from, setFrom] = useState(() => ymd(new Date(Date.now() - 6 * 86_400_000)));
  const [to, setTo] = useState(() => ymd(new Date()));
  const q = useQuery({
    queryKey: [...PHARMACY_KEY, 'insights', from, to],
    queryFn: ({ signal }) => fetchInsights(from, to, signal),
  });
  const d = q.data;
  const pct = d && d.sales > 0 ? Math.round((d.margin / d.sales) * 100) : 0;
  return (
    <>
      <PageHeader
        subtitle="Pharmacy sales, cost and margin. Returned units are taken out; cancelled bills are left out."
        actions={
          <div className="row">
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
        }
      />
      {!d ? (
        <Spinner dark />
      ) : (
        <>
          <div className="kpis mb-2">
            <div className="kpi kpi-teal">
              <div className="kpi-icon">
                <IndianRupee aria-hidden="true" />
              </div>
              <div>
                <div className="kpi-label">Sales</div>
                <div className="kpi-value">{formatRupees(d.sales)}</div>
                <div className="kpi-sub">{d.bills} bills</div>
              </div>
            </div>
            <div className="kpi kpi-success">
              <div className="kpi-icon">
                <TrendingUp aria-hidden="true" />
              </div>
              <div>
                <div className="kpi-label">Margin</div>
                <div className="kpi-value">{formatRupees(d.margin)}</div>
                <div className="kpi-sub">{pct}% of sales</div>
              </div>
            </div>
            <div className="kpi kpi-navy">
              <div className="kpi-icon">
                <UserRound aria-hidden="true" />
              </div>
              <div>
                <div className="kpi-label">Registered patients</div>
                <div className="kpi-value">{formatRupees(d.registered)}</div>
              </div>
            </div>
            <div className="kpi kpi-purple">
              <div className="kpi-icon">
                <Receipt aria-hidden="true" />
              </div>
              <div>
                <div className="kpi-label">Walk-in</div>
                <div className="kpi-value">{formatRupees(d.walkIn)}</div>
              </div>
            </div>
          </div>
          <div className="grid grid-2">
            <section className="card">
              <header className="card-head">
                <h2>By day</h2>
              </header>
              <div className="table-scroll">
                <table className="table dense">
                  <thead>
                    <tr>
                      <th>Day</th>
                      <th className="ta-right">Bills</th>
                      <th className="ta-right">Sales</th>
                      <th className="ta-right">Cost</th>
                      <th className="ta-right">Margin</th>
                    </tr>
                  </thead>
                  <tbody>
                    {d.days.map((x) => (
                      <tr key={x.day}>
                        <td>{formatDate(x.day)}</td>
                        <td className="ta-right">{x.bills}</td>
                        <td className="ta-right">{formatRupees(x.sales)}</td>
                        <td className="ta-right">{formatRupees(x.cost)}</td>
                        <td className="ta-right">{formatRupees(x.margin)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
            <section className="card">
              <header className="card-head">
                <h2>Top medicines</h2>
              </header>
              <div className="table-scroll">
                <table className="table dense">
                  <thead>
                    <tr>
                      <th>Medicine</th>
                      <th className="ta-right">Qty</th>
                      <th className="ta-right">Sales</th>
                      <th className="ta-right">Margin</th>
                    </tr>
                  </thead>
                  <tbody>
                    {d.topItems.map((x) => (
                      <tr key={x.itemName}>
                        <td>{x.itemName}</td>
                        <td className="ta-right">{x.qty}</td>
                        <td className="ta-right">{formatRupees(x.sales)}</td>
                        <td className="ta-right">{formatRupees(x.margin)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          </div>
        </>
      )}
    </>
  );
}
