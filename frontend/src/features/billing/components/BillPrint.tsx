import { amountInWords } from '@/shared/print/amountInWords';
import {
  PrintFacts,
  PrintFooter,
  PrintHeader,
  PrintItems,
  PrintSheet,
  PrintTotals,
} from '@/shared/print/PrintKit';
import { printMoney } from '@/shared/print/printMoney';
import { usePrintProfile } from '@/shared/print/printProfile';
import { formatDateTime } from '@/shared/lib/format';
import { Barcode } from '@/shared/ui/Barcode';
import { groupLines, STATUS_LABEL, type Bill } from '../api';

const GENDER: Record<string, string> = { M: 'Male', F: 'Female', O: 'Other' };
const MODE: Record<string, string> = { CASH: 'Cash', UPI: 'UPI', CARD: 'Card', OTHER: 'Other' };

/** The hospital / walk-in bill cum receipt (docs/design/bill-prints, page 2). */
export function BillPrint({ bill: b, printedBy }: { bill: Bill; printedBy: string }) {
  const profile = usePrintProfile();
  const paidRows = b.payments.filter((p) => p.kind !== 'REFUND');
  const refunds = b.payments.filter((p) => p.kind === 'REFUND');
  const receiptNos = [...new Set(paidRows.map((p) => p.receiptNo))];
  const modes = paidRows
    .map(
      (p) =>
        `${MODE[p.mode] ?? p.mode} Rs ${printMoney(p.amount)}${p.reference ? ` (${p.reference})` : ''}`,
    )
    .join(', ');
  const lastLabel =
    b.status === 'PAID' ? 'Amount Paid' : b.status === 'CANCELLED' ? 'Refunded' : 'Balance Due';
  const lastValue =
    b.status === 'PAID' ? b.paid : b.status === 'CANCELLED' ? b.refunded : b.balance;
  return (
    <PrintSheet>
      <PrintHeader
        title={b.paid > 0 ? 'BILL CUM RECEIPT' : 'BILL'}
        unit="Hospital Services"
        {...(b.status === 'CANCELLED' ? { copy: 'CANCELLED' } : {})}
      />
      <PrintFacts
        left={[
          ['Patient Name', b.patient.name],
          ['Patient ID', b.patient.uhid],
          ['Gender | Age', `${GENDER[b.patient.gender] ?? b.patient.gender} | ${b.patient.age}`],
          ['Mobile', b.patient.mobile],
          [
            'Requested By',
            b.requestedBy === 'OUTSIDE'
              ? `${b.outsideDoctor ?? ''} (outside)`
              : b.requestedBy === 'DOCTOR'
                ? (b.doctor ?? 'Hospital doctor')
                : 'Patient',
          ],
        ]}
        right={[
          ['Bill No', b.billNo],
          ['Receipt No', receiptNos.join(', ') || '—'],
          ['Bill Date', formatDateTime(b.createdAt)],
          ['Status', STATUS_LABEL[b.status]],
        ]}
      />
      <PrintItems
        groups={groupLines(b.lines).map((g) => ({
          name: g.name,
          lines: g.lines.map((l) => ({
            key: String(l.lineNo),
            name: l.name.toUpperCase(),
            code: l.code,
            qty: l.qty,
            rate: l.rate,
            amount: l.amount,
          })),
        }))}
      />
      <PrintTotals
        notes={
          <>
            {b.discount ? (
              <p>
                <b>Discount</b> - {printMoney(b.discount)}
                {b.discountReason ? ` (${b.discountReason})` : ''}
              </p>
            ) : null}
            {modes ? (
              <p>
                <b>Payment Mode</b> - {modes}
              </p>
            ) : null}
            {refunds.length ? (
              <p>
                <b>Refund</b> -{' '}
                {refunds
                  .map((r) => `${MODE[r.mode] ?? r.mode} Rs ${printMoney(r.amount)}`)
                  .join(', ')}
              </p>
            ) : null}
          </>
        }
        totals={[
          ['Total', b.gross],
          ...(b.discount ? [['Discount', b.discount] as const] : []),
          ['Net Amount', b.net],
          ['Round Off', b.roundOff],
          ['Paid', b.paid],
          [lastLabel, lastValue],
        ]}
      />
      {b.lab && b.lab.status !== 'CANCELLED' ? (
        <div className="pk-lab">
          <div className="pk-lab-bar">
            <Barcode text={b.lab.sid} />
            <span>SID {b.lab.sid}</span>
          </div>
          <div>
            <p>
              <b>Lab token: {b.lab.token}</b>
              {b.lab.priority === 'ROUTINE' ? '' : ` (${b.lab.priority})`}
            </p>
            <p>
              <b>Please collect your report on:</b> {formatDateTime(b.lab.reportDueAt)}
            </p>
            <p>Reports are kept for {b.lab.reportKeepDays} days. Bring this bill.</p>
          </div>
        </div>
      ) : null}
      <p className="pk-words">
        <b>Amount in words:</b> {amountInWords(b.payable)}
      </p>
      {profile.gstNote ? <p className="pk-note strong">{profile.gstNote}</p> : null}
      <PrintFooter
        prepared={`Prepared By: ${b.createdBy} | Prepared On: ${formatDateTime(b.createdAt)}`}
        printedBy={printedBy}
      />
    </PrintSheet>
  );
}
