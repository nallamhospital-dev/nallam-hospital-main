import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { ScrollText } from 'lucide-react';
import { useState } from 'react';
import { formatDateTime } from '@/shared/lib/format';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchHistory, STORE_KEY, ymd } from '../api';

const KIND: Record<string, string> = {
  GRN: 'From supplier',
  TRANSFER_OUT: 'Out',
  RETURN: 'Back to store',
  ADJUSTMENT: 'Correction',
  EXPIRY: 'Expired write-off',
  SUPPLIER_RETURN: 'To supplier',
};

/**
 * Store Log (demo store-log.js): one line per hand-over at the Central Store, never typed —
 * store stock before → after, so the last line always equals the shelf.
 */
export function StoreLogPage() {
  const [from, setFrom] = useState(() => ymd(new Date(Date.now() - 6 * 86_400_000)));
  const [to, setTo] = useState(() => ymd(new Date()));
  const [page, setPage] = useState(0);
  const query = useQuery({
    queryKey: [...STORE_KEY, 'log', from, to, page],
    queryFn: () => fetchHistory({ from, to, place: 'CENTRAL_STORE', type: '', page }),
    placeholderData: keepPreviousData,
  });
  const data = query.data;
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  return (
    <>
      <PageHeader subtitle="Every hand-over at the Central Store with the store's stock before and after. Written by the system, never typed." />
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
                  <th>Kind</th>
                  <th className="ta-right">Qty</th>
                  <th className="ta-right">Store before → after</th>
                  <th>Ref</th>
                  <th>By</th>
                </tr>
              </thead>
              <tbody>
                {data.rows.map((m) => {
                  const qty = m.qtyIn || m.qtyOut;
                  const before = m.balanceAfter - m.qtyIn + m.qtyOut;
                  return (
                    <tr key={m.id}>
                      <td className="small">{formatDateTime(m.at)}</td>
                      <td>
                        {m.itemName}
                        <div className="cell-sub">{m.batchNo}</div>
                      </td>
                      <td>{KIND[m.type] ?? m.type}</td>
                      <td className="ta-right">
                        {m.qtyIn ? '+' : '−'}
                        {qty}
                      </td>
                      <td className="ta-right">
                        {before} → <strong>{m.balanceAfter}</strong>
                      </td>
                      <td className="small">{m.ref ?? ''}</td>
                      <td className="small">{m.by}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={ScrollText} title="Nothing moved at the store in this period" />
        )}
        {data && pages > 1 ? (
          <div className="row-between mt-1">
            <span className="muted small">
              {data.total} lines · page {page + 1} of {pages}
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
