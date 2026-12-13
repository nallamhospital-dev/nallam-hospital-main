import { useQuery } from '@tanstack/react-query';
import { PackageOpen, Plus } from 'lucide-react';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { formatDate, formatDateTime, formatRupees } from '@/shared/lib/format';
import { Badge } from '@/shared/ui/Badge';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchGrns, GRN_LABEL, GRN_TONE, STORE_KEY, ymd } from '../api';

/** Received Stock (demo grn.js renderList): every supplier bill taken in. */
export function ReceivedStockPage() {
  const navigate = useNavigate();
  const [from, setFrom] = useState(() => ymd(new Date(Date.now() - 29 * 86_400_000)));
  const [to, setTo] = useState(() => ymd(new Date()));
  const query = useQuery({
    queryKey: [...STORE_KEY, 'grns', from, to],
    queryFn: () => fetchGrns(from, to),
  });
  return (
    <>
      <PageHeader
        subtitle="Supplier bills received into the Central Store, newest first."
        actions={
          <Link className="btn btn-primary" to="/grn/new">
            <Plus aria-hidden="true" />
            Receive Stock
          </Link>
        }
      />
      <section className="inv-workbench card">
        <div className="toolbar inv-toolbar">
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
        {!query.data ? (
          <Spinner dark />
        ) : query.data.length ? (
          <div className="table-scroll">
            <table className="table">
              <thead>
                <tr>
                  <th>GRN</th>
                  <th>Supplier</th>
                  <th>Invoice</th>
                  <th className="ta-right">Total</th>
                  <th>Status</th>
                  <th>Received</th>
                </tr>
              </thead>
              <tbody>
                {query.data.map((g) => (
                  <tr
                    key={g.id}
                    className="clickable"
                    onClick={() => {
                      void navigate(`/grn/${String(g.id)}`);
                    }}
                  >
                    <td className="mono strong">{g.grnNo}</td>
                    <td>{g.supplier}</td>
                    <td>
                      {g.invoiceNo}
                      <div className="cell-sub">{formatDate(g.invoiceDate)}</div>
                    </td>
                    <td className="ta-right">{formatRupees(g.total)}</td>
                    <td>
                      <Badge tone={GRN_TONE[g.status]}>{GRN_LABEL[g.status]}</Badge>
                    </td>
                    <td className="small">
                      {formatDateTime(g.createdAt)}
                      <div className="cell-sub">{g.createdBy}</div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={PackageOpen} title="No bills received in this period" />
        )}
      </section>
    </>
  );
}
