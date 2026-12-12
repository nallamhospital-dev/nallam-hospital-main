import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Printer, Receipt } from 'lucide-react';
import { Link, useParams } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { formatDateTime } from '@/shared/lib/format';
import { amountInWords } from '@/shared/print/amountInWords';
import { PrintFacts, PrintFooter, PrintHeader, PrintSheet } from '@/shared/print/PrintKit';
import { printMoney } from '@/shared/print/printMoney';
import { usePrintProfile } from '@/shared/print/printProfile';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchReceipt, MODE_LABEL } from '../api';

/** A printable payment receipt (docs/design/bill-prints, page 1). */
export function ReceiptPage() {
  const { receiptNo = '' } = useParams();
  const { data: me } = useCurrentUser();
  const profile = usePrintProfile();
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
  const refund = r.kind === 'REFUND';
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
      <div className="pk-print">
        <PrintSheet>
          <PrintHeader title={refund ? 'REFUND RECEIPT' : 'RECEIPT'} unit="Main Counter" />
          <PrintFacts
            left={[
              ['Patient Name', patient ? patient.fullName : '—'],
              ['Patient ID', patient ? patient.uhid : '—'],
            ]}
            right={[
              ['Receipt No', r.receiptNo],
              ['Receipt Date', formatDateTime(r.paidAt)],
              ['Towards', purpose],
            ]}
          />
          <p>
            {refund ? 'Paid back to ' : 'Received with thanks from '}
            <b>{patient ? patient.fullName : 'the patient'}</b> the sum of{' '}
            <b>{amountInWords(r.total)}</b> as per the details below, on{' '}
            <b>{formatDateTime(r.paidAt)}</b>.
          </p>
          <table className="pk-table">
            <thead>
              <tr>
                <th>Sl. No</th>
                <th>Receipt No</th>
                <th>Mode</th>
                <th className="r">Amount</th>
                <th className="r">Transaction Details</th>
              </tr>
            </thead>
            <tbody>
              {r.parts.map((p) => (
                <tr key={p.partNo}>
                  <td>{p.partNo}</td>
                  <td>{r.receiptNo}</td>
                  <td>{MODE_LABEL[p.mode] ?? p.mode}</td>
                  <td className="r">{printMoney(p.amount)}</td>
                  <td className="r">
                    {p.reference
                      ? `Reference: ${p.reference}`
                      : p.tendered != null
                        ? `Cash given ${printMoney(p.tendered)} · Change ${printMoney(p.changeGiven ?? 0)}`
                        : ''}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="pk-center pk-total-line">Total: {printMoney(r.total)}</p>
          {profile.receiptNote ? (
            <p className="pk-note">
              <b>Note:</b> {profile.receiptNote}
            </p>
          ) : null}
          <PrintFooter
            prepared={`Prepared By: ${collectedBy} | Prepared On: ${formatDateTime(r.paidAt)}`}
            printedBy={me?.fullName ?? ''}
          />
        </PrintSheet>
      </div>
    </>
  );
}
