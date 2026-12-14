import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Plus, Printer } from 'lucide-react';
import { useEffect, useRef } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { formatDate, formatDateTime } from '@/shared/lib/format';
import { amountInWords } from '@/shared/print/amountInWords';
import {
  PrintFacts,
  PrintFooter,
  PrintHeader,
  PrintSheet,
  PrintTotals,
} from '@/shared/print/PrintKit';
import { printMoney } from '@/shared/print/printMoney';
import { usePrintProfile } from '@/shared/print/printProfile';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchReceiptProfile, fetchSale, PHARMACY_KEY, saleKey, STATUS_LABEL } from '../api';

/** The pharmacy bill cum receipt, with GST split and drug licence (K10 §6). */
export function SalePrintPage() {
  const { id = '' } = useParams();
  const [params] = useSearchParams();
  const { data: me } = useCurrentUser();
  const profile = usePrintProfile();
  const query = useQuery({ queryKey: saleKey(id), queryFn: ({ signal }) => fetchSale(id, signal) });
  const extra = useQuery({
    queryKey: [...PHARMACY_KEY, 'receipt-profile'],
    queryFn: fetchReceiptProfile,
    staleTime: 300_000,
  });
  const printed = useRef(false);
  const ready = query.data !== undefined && extra.data !== undefined && profile.ready;

  useEffect(() => {
    if (ready && params.get('auto') === '1' && !printed.current) {
      printed.current = true;
      window.print();
    }
  }, [ready, params]);

  if (query.isError) return <Alert tone="danger">The bill could not be loaded. Try again.</Alert>;
  if (!query.data) return <Spinner dark />;
  const s = query.data;
  const licence = [
    extra.data?.drugLicence && `DL ${extra.data.drugLicence}`,
    extra.data?.gstin && `GSTIN ${extra.data.gstin}`,
  ]
    .filter(Boolean)
    .join(' · ');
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
          Print
        </Button>
        <Link className="btn btn-secondary" to={`/pharmacy/bills/${id}`}>
          <ArrowLeft aria-hidden="true" />
          Open bill
        </Link>
        <Link className="btn btn-ghost" to="/pharmacy/bill">
          <Plus aria-hidden="true" />
          New sale
        </Link>
      </div>
      <div className="pk-print">
        <PrintSheet>
          <PrintHeader
            title={s.paid > 0 ? 'BILL CUM RECEIPT' : 'BILL'}
            unit={licence ? `Pharmacy · ${licence}` : 'Pharmacy'}
            {...(s.status === 'CANCELLED' ? { copy: 'CANCELLED' } : {})}
          />
          <PrintFacts
            left={[
              ['Customer', s.customerName],
              ['Patient ID', s.uhid ?? 'Walk-in'],
              ['Mobile', s.customerPhone ?? '—'],
              ['Doctor', s.doctorName ?? '—'],
            ]}
            right={[
              ['Bill No', s.billNo],
              ['Receipt No', s.receiptNo ?? '—'],
              ['Bill Date', formatDateTime(s.createdAt)],
              ['Status', STATUS_LABEL[s.status]],
            ]}
          />
          <table className="pk-table">
            <thead>
              <tr>
                <th>#</th>
                <th>Medicine</th>
                <th>Batch</th>
                <th>Expiry</th>
                <th>Qty</th>
                <th>MRP</th>
                <th>GST %</th>
                <th>Amount</th>
              </tr>
            </thead>
            <tbody>
              {s.lines.map((l) => (
                <tr key={l.id}>
                  <td>{l.lineNo}</td>
                  <td>{l.itemName}</td>
                  <td>{l.batchNo}</td>
                  <td>{formatDate(l.expiryDate)}</td>
                  <td>{l.qty}</td>
                  <td>{printMoney(l.mrp)}</td>
                  <td>{l.gstPct}</td>
                  <td>{printMoney(l.amount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <PrintTotals
            notes={
              <>
                <p>
                  <b>Amount in words:</b> {amountInWords(s.total)}
                </p>
                <p>
                  Taxable Rs {printMoney(s.taxable)} · GST Rs {printMoney(s.gst)} (MRP includes GST)
                </p>
                {extra.data?.note ? <p>{extra.data.note}</p> : null}
              </>
            }
            totals={[
              ['Gross', s.gross],
              ['Round off', s.roundOff],
              ...(s.refunded ? ([['Refunded', s.refunded]] as const) : []),
              [s.due > 0 ? 'Balance Due' : 'Amount Paid', s.due > 0 ? s.due : s.paid],
            ]}
          />
          <PrintFooter
            prepared={`Prepared By: ${s.createdByName}`}
            printedBy={me?.fullName ?? ''}
          />
        </PrintSheet>
      </div>
    </>
  );
}
