import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Printer } from 'lucide-react';
import { Link, useParams } from 'react-router';
import { formatDate, formatDateTime, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchGrn, GRN_LABEL, GRN_TONE, STORE_KEY } from '../api';

/** One received bill (demo grn.js renderDetails). Posted bills are locked. */
export function GrnPage() {
  const { id = '' } = useParams();
  const query = useQuery({ queryKey: [...STORE_KEY, 'grn', id], queryFn: () => fetchGrn(id) });
  if (query.isError) return <Alert tone="danger">The bill could not be loaded.</Alert>;
  if (!query.data) return <Spinner dark />;
  const g = query.data;
  return (
    <>
      <div className="row-between mb-2 no-print">
        <div className="row">
          <Badge tone={GRN_TONE[g.status]}>{GRN_LABEL[g.status]}</Badge>
          <span className="muted small">
            {g.grnNo} · {g.supplier} · invoice {g.invoiceNo} of {formatDate(g.invoiceDate)} · by{' '}
            {g.createdBy}
          </span>
        </div>
        <div className="row">
          <Button
            variant="secondary"
            onClick={() => {
              window.print();
            }}
          >
            <Printer aria-hidden="true" />
            Print
          </Button>
          <Link className="btn btn-ghost" to="/grn">
            <ArrowLeft aria-hidden="true" />
            Received Stock
          </Link>
        </div>
      </div>
      {g.exceptions ? (
        <Alert tone={g.status === 'POSTED' ? 'info' : 'warning'}>
          {g.status === 'POSTED' ? 'Approved by the owner: ' : 'Needs the owner: '}
          {g.exceptions}
        </Alert>
      ) : null}
      <section className="card mt-2">
        <div className="table-scroll">
          <table className="table dense">
            <thead>
              <tr>
                <th>#</th>
                <th>Item</th>
                <th>Batch</th>
                <th>Expiry</th>
                <th className="ta-right">Invoice</th>
                <th className="ta-right">Received</th>
                <th className="ta-right">Rate</th>
                <th className="ta-right">MRP</th>
                <th className="ta-right">GST %</th>
                <th className="ta-right">Amount</th>
              </tr>
            </thead>
            <tbody>
              {g.lines.map((l) => (
                <tr key={l.lineNo}>
                  <td>{l.lineNo}</td>
                  <td>
                    {l.itemName}
                    <div className="cell-sub">{l.unit}</div>
                  </td>
                  <td className="mono">{l.batchNo}</td>
                  <td>{l.expiryDate ? formatDate(l.expiryDate) : '—'}</td>
                  <td className="ta-right">{l.invoiceQty}</td>
                  <td className="ta-right">{l.receivedQty}</td>
                  <td className="ta-right">{formatRupees(l.rate)}</td>
                  <td className="ta-right">{l.mrp == null ? '—' : formatRupees(l.mrp)}</td>
                  <td className="ta-right">{l.gstPct}</td>
                  <td className="ta-right">{formatRupees(l.amount)}</td>
                </tr>
              ))}
              <tr className="recon-total">
                <td colSpan={9}>Value before GST · GST · Total</td>
                <td className="ta-right">
                  {formatRupees(g.subtotal)} · {formatRupees(g.tax)} · {formatRupees(g.total)}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
      <p className="muted small mt-1">
        Documents: {g.docsNote ?? '—'} ·{' '}
        {g.postedAt ? `Posted ${formatDateTime(g.postedAt)}` : 'Not posted'}
      </p>
    </>
  );
}
