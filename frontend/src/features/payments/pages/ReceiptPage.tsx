import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Printer, Receipt } from 'lucide-react';
import { Link, useParams } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { DocMeta, Letterhead, SignBlock } from '@/shared/ui/Letterhead';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchReceipt, MODE_LABEL } from '../api';

/** A printable payment receipt (demo: registration receipt, docs.js letterhead). */
export function ReceiptPage() {
  const { receiptNo = '' } = useParams();
  const query = useQuery({
    queryKey: ['receipt', receiptNo],
    queryFn: () => fetchReceipt(receiptNo),
  });
  if (query.isError) {
    return query.error instanceof ApiRequestError && query.error.status === 404 ? (
      <EmptyState icon={Receipt} title="Receipt not found" />
    ) : (
      <Alert tone="danger">The server could not be reached. Check the network and try again.</Alert>
    );
  }
  if (!query.data) return <Spinner dark />;
  const { receipt: r, patient, collectedBy, purpose } = query.data;
  return (
    <>
      <div className="row mb-2 no-print">
        <Button
          variant="primary"
          onClick={() => {
            window.print();
          }}
        >
          <Printer aria-hidden="true" />
          Print receipt
        </Button>
        {patient ? (
          <Link className="btn btn-ghost" to={`/patients/${String(patient.id)}`}>
            <ArrowLeft aria-hidden="true" />
            Back to patient
          </Link>
        ) : null}
      </div>
      <article className="doc">
        <Letterhead title="Payment Receipt" sub={purpose} code={r.receiptNo} />
        <DocMeta
          pairs={[
            ['Receipt No', r.receiptNo],
            ['Date', formatDateTime(r.paidAt)],
            ['Patient', patient ? patient.fullName : '—'],
            ['Patient ID', patient ? patient.uhid : '—'],
          ]}
        />
        <table className="table dense mt-2">
          <thead>
            <tr>
              <th>Particulars</th>
              <th>Mode</th>
              <th>Reference</th>
              <th className="ta-right">Amount</th>
            </tr>
          </thead>
          <tbody>
            {r.parts.map((p) => (
              <tr key={p.partNo}>
                <td>{purpose}</td>
                <td>{MODE_LABEL[p.mode] ?? p.mode}</td>
                <td className="small">{p.reference ?? ''}</td>
                <td className="ta-right">{formatRupees(p.amount)}</td>
              </tr>
            ))}
            <tr className="recon-total">
              <td colSpan={3}>Total received</td>
              <td className="ta-right">{formatRupees(r.total)}</td>
            </tr>
          </tbody>
        </table>
        {r.parts.some((p) => p.tendered != null) ? (
          <p className="small mt-1">
            Cash given {formatRupees(r.parts.find((p) => p.tendered != null)?.tendered ?? 0)} ·
            change returned{' '}
            {formatRupees(r.parts.find((p) => p.changeGiven != null)?.changeGiven ?? 0)}
          </p>
        ) : null}
        <SignBlock people={[['Received by', collectedBy]]} />
        <p className="rc-small">This is a computer-generated document.</p>
      </article>
    </>
  );
}
