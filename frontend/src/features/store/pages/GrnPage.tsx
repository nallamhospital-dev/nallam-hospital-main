import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, FileUp, Printer } from 'lucide-react';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { formatDate, formatDateTime, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { Spinner } from '@/shared/ui/Spinner';
import { billDiffers } from '../billMoney';
import {
  docUrl,
  fetchDocs,
  fetchGrn,
  GRN_LABEL,
  GRN_TONE,
  problem,
  STORE_KEY,
  uploadDoc,
} from '../api';

const EXCEPTION = {
  POSTED: { tone: 'info', text: 'Approved by the owner:' },
  PENDING_APPROVAL: { tone: 'warning', text: 'Waiting for the owner, not in stock yet:' },
  REJECTED: { tone: 'danger', text: 'Rejected by the owner, nothing came into stock:' },
} as const;

/** One received bill (demo grn.js renderDetails). Posted bills are locked. */
export function GrnPage() {
  const { id = '' } = useParams();
  const query = useQuery({ queryKey: [...STORE_KEY, 'grn', id], queryFn: () => fetchGrn(id) });
  const queryClient = useQueryClient();
  const docsKey = [...STORE_KEY, 'grn-docs', id];
  const docs = useQuery({ queryKey: docsKey, queryFn: () => fetchDocs(id) });
  const [kind, setKind] = useState<'INVOICE' | 'PHOTO'>('INVOICE');
  const upload = useMutation({
    mutationFn: (file: File) => uploadDoc(id, kind, file),
    onSuccess: (list) => {
      queryClient.setQueryData(docsKey, list);
    },
  });
  if (query.isError) return <Alert tone="danger">The bill could not be loaded.</Alert>;
  if (!query.data) return <Spinner dark />;
  const g = query.data;
  return (
    <>
      <div className="row-between mb-2">
        <div className="row">
          <Badge tone={GRN_TONE[g.status]}>{GRN_LABEL[g.status]}</Badge>
          <span className="muted small">
            {g.grnNo} · {g.supplier} · invoice {g.invoiceNo} of {formatDate(g.invoiceDate)} · by{' '}
            {g.createdBy}
          </span>
        </div>
        <div className="row no-print">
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
        <Alert tone={EXCEPTION[g.status].tone}>
          {EXCEPTION[g.status].text} {g.exceptions}
        </Alert>
      ) : null}
      {g.billTotal != null && billDiffers(g.billDiff) ? (
        <Alert tone="warning">
          <strong>Bill total does not match.</strong> The supplier&apos;s bill says{' '}
          {formatRupees(g.billTotal)}, which is {formatRupees(Math.abs(g.billDiff))}{' '}
          {g.billDiff > 0 ? 'more' : 'less'} than the billed quantities below come to with GST.
        </Alert>
      ) : null}
      <section className="card mt-2">
        <div className="table-scroll">
          <table className="table dense">
            <thead>
              <tr>
                <th>S No</th>
                <th>Item</th>
                <th>Batch</th>
                <th>Expiry</th>
                <th className="ta-right">Invoice</th>
                <th className="ta-right">Received</th>
                <th className="ta-right">Rate</th>
                <th className="ta-right">MRP</th>
                <th className="ta-right">GST %</th>
                <th className="ta-right">GST amount</th>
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
                  <td className="ta-right">{formatRupees(l.gstAmount)}</td>
                  <td className="ta-right">{formatRupees(l.amount)}</td>
                </tr>
              ))}
              <tr className="recon-total">
                <td colSpan={10}>Value before GST · GST · Total</td>
                <td className="ta-right">
                  {formatRupees(g.subtotal)} · {formatRupees(g.tax)} · {formatRupees(g.total)}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
      <section className="card mt-2 no-print">
        <header className="card-head">
          <h2>Invoice and delivery photos</h2>
          <span className="inv-cnt">{docs.data?.length ?? 0}</span>
        </header>
        <div className="card-body">
          {problem(upload.error) ? <Alert tone="danger">{problem(upload.error)}</Alert> : null}
          <div className="row mb-1">
            <select
              className="input"
              aria-label="Document kind"
              value={kind}
              onChange={(e) => {
                setKind(e.target.value as 'INVOICE' | 'PHOTO');
              }}
            >
              <option value="INVOICE">Invoice copy</option>
              <option value="PHOTO">Delivery photo</option>
            </select>
            <label className="btn btn-secondary">
              <FileUp aria-hidden="true" />
              {upload.isPending ? 'Uploading…' : 'Upload PDF / JPG / PNG'}
              <input
                type="file"
                accept=".pdf,.jpg,.jpeg,.png"
                className="sr-only"
                aria-label="Upload document"
                onChange={(e) => {
                  const f = e.target.files?.[0];
                  if (f) upload.mutate(f);
                  e.target.value = '';
                }}
              />
            </label>
          </div>
          {docs.data?.length ? (
            <ul className="pick-list">
              {docs.data.map((d) => (
                <li key={d.fileId}>
                  <a href={docUrl(id, d.fileId)} target="_blank" rel="noreferrer">
                    {d.kind === 'INVOICE' ? 'Invoice' : 'Photo'} · {d.name}
                  </a>
                  <span className="muted small">
                    {' '}
                    · {formatDateTime(d.uploadedAt)} · {d.by}
                  </span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="muted small">
              Nothing uploaded yet. Uploading later never changes stock.
            </p>
          )}
        </div>
      </section>
      <p className="muted small mt-1">
        Documents: {g.docsNote ?? '—'} ·{' '}
        {g.postedAt ? `Posted ${formatDateTime(g.postedAt)}` : 'Not posted'}
      </p>
    </>
  );
}
