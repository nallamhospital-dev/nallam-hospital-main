import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { History } from 'lucide-react';
import { useState } from 'react';
import { formatDateTime } from '@/shared/lib/format';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchHistory, MOVE_LABEL, STORE_KEY, ymd } from '../api';

/** Stock History (demo movements.js): every movement, append-only, newest first. */
export function StockHistoryPage() {
  const [from, setFrom] = useState(() => ymd(new Date(Date.now() - 6 * 86_400_000)));
  const [to, setTo] = useState(() => ymd(new Date()));
  const [place, setPlace] = useState('');
  const [type, setType] = useState('');
  const [page, setPage] = useState(0);
  const query = useQuery({
    queryKey: [...STORE_KEY, 'history', from, to, place, type, page],
    queryFn: () => fetchHistory({ from, to, place, type, page }),
    placeholderData: keepPreviousData,
  });
  const data = query.data;
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  return (
    <>
      <PageHeader subtitle="Every stock movement at every place. Balances are always the sum of these lines." />
      <section className="inv-workbench card">
        <div className="toolbar inv-toolbar">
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
            aria-label="Place"
            value={place}
            onChange={(e) => {
              setPlace(e.target.value);
              setPage(0);
            }}
          >
            <option value="">All places</option>
            <option value="CENTRAL_STORE">Central Store</option>
            <option value="PHARMACY">Pharmacy</option>
          </select>
          <select
            className="input"
            aria-label="Kind"
            value={type}
            onChange={(e) => {
              setType(e.target.value);
              setPage(0);
            }}
          >
            <option value="">All kinds</option>
            {Object.entries(MOVE_LABEL).map(([v, l]) => (
              <option key={v} value={v}>
                {l}
              </option>
            ))}
          </select>
        </div>
        {!data ? (
          <Spinner dark />
        ) : data.rows.length ? (
          <div className="table-scroll">
            <table className="table dense">
              <thead>
                <tr>
                  <th>When</th>
                  <th>Item / batch</th>
                  <th>Place</th>
                  <th>Kind</th>
                  <th className="ta-right">In</th>
                  <th className="ta-right">Out</th>
                  <th className="ta-right">Balance</th>
                  <th>Ref</th>
                  <th>By</th>
                </tr>
              </thead>
              <tbody>
                {data.rows.map((m) => (
                  <tr key={m.id}>
                    <td className="small">{formatDateTime(m.at)}</td>
                    <td>
                      {m.itemName}
                      <div className="cell-sub">{m.batchNo}</div>
                    </td>
                    <td>{m.place}</td>
                    <td>{MOVE_LABEL[m.type] ?? m.type}</td>
                    <td className="ta-right">{m.qtyIn || ''}</td>
                    <td className="ta-right">{m.qtyOut || ''}</td>
                    <td className="ta-right strong">{m.balanceAfter}</td>
                    <td className="small">{m.ref ?? ''}</td>
                    <td className="small">{m.by}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={History} title="No movements in this period" />
        )}
        {data && pages > 1 ? (
          <div className="row-between mt-1">
            <span className="muted small">
              {data.total} movements · page {page + 1} of {pages}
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
