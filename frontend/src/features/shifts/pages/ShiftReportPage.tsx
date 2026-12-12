import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, BadgeCheck, Printer, Timer } from 'lucide-react';
import { Link, useParams } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { DocMeta, Letterhead, SignBlock } from '@/shared/ui/Letterhead';
import { Spinner } from '@/shared/ui/Spinner';
import { COUNTER_LABEL, fetchReport, SHIFT_LABEL, SHIFTS_KEY, verifyShift, timeOf } from '../api';
import { ModeTable } from '../components/ModeTable';

/** Shift Closing Report (demo shifts.js renderDetail), printable. */
export function ShiftReportPage() {
  const { id = '' } = useParams();
  const toast = useToast();
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: [...SHIFTS_KEY, 'report', id],
    queryFn: () => fetchReport(id),
  });
  const verify = useMutation({
    mutationFn: (shiftId: number) => verifyShift(shiftId),
    onSuccess: () => {
      toast('Shift verified.', 'success');
      void queryClient.invalidateQueries({ queryKey: SHIFTS_KEY });
    },
  });

  if (query.isError) {
    const e = query.error;
    if (e instanceof ApiRequestError && (e.status === 404 || e.status === 403)) {
      return (
        <EmptyState icon={Timer} title={e.status === 404 ? 'Shift not found' : 'Not your shift'}>
          {e.status === 403 ? 'You can open only your own shift reports.' : null}
        </EmptyState>
      );
    }
    return (
      <Alert tone="danger">The server could not be reached. Check the network and try again.</Alert>
    );
  }
  if (!query.data) return <Spinner dark />;
  const r = query.data;
  const s = r.shift;
  const counted = Object.entries(r.closingCount).sort((a, b) => Number(b[0]) - Number(a[0]));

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
          Print shift report
        </Button>
        {r.canVerify ? (
          <Button
            variant="secondary"
            busy={verify.isPending}
            onClick={() => {
              verify.mutate(s.id);
            }}
          >
            <BadgeCheck aria-hidden="true" />
            Mark verified
          </Button>
        ) : null}
        <Link className="btn btn-ghost" to="/shifts">
          <ArrowLeft aria-hidden="true" />
          Back
        </Link>
      </div>
      {verify.error instanceof ApiRequestError ? (
        <Alert tone="danger">{verify.error.message}</Alert>
      ) : null}
      <article className="doc">
        <Letterhead
          title="Shift Closing Report"
          sub={`${s.slotName} shift · ${COUNTER_LABEL[s.counter]}`}
          code={s.shiftNo}
        />
        <DocMeta
          pairs={[
            ['Cashier', s.userName],
            ['Started', formatDateTime(s.startedAt)],
            ['Closed', s.closedAt ? formatDateTime(s.closedAt) : 'In progress'],
            ['Status', SHIFT_LABEL[s.status]],
            ['Opening float', formatRupees(s.openingFloat)],
            ['Expected cash', formatRupees(s.expectedCash ?? r.summary.expectedCash)],
            ['Counted cash', s.countedCash == null ? '—' : formatRupees(s.countedCash)],
            ['Difference', s.difference == null ? '—' : formatRupees(s.difference)],
          ]}
        />
        <div className="grid grid-2 mt-2">
          <div>
            <h3 className="doc-h">Collections</h3>
            <ModeTable summary={r.summary} />
          </div>
          <div>
            <h3 className="doc-h">Cash count</h3>
            {counted.length ? (
              <table className="table dense">
                <tbody>
                  {counted.map(([d, n]) => (
                    <tr key={d}>
                      <td>
                        ₹{d} × {n}
                      </td>
                      <td className="ta-right">{formatRupees(Number(d) * n)}</td>
                    </tr>
                  ))}
                  <tr className="recon-total">
                    <td>Total</td>
                    <td className="ta-right">{formatRupees(s.countedCash ?? 0)}</td>
                  </tr>
                </tbody>
              </table>
            ) : (
              <p className="muted">Not counted yet.</p>
            )}
            <h3 className="doc-h mt-2">Handover</h3>
            <p>
              {s.handoverToName ? (
                <>
                  To <strong>{s.handoverToName}</strong> —{' '}
                  {s.handoverAcceptedAt
                    ? `accepted ${formatDateTime(s.handoverAcceptedAt)}`
                    : 'waiting for acceptance'}
                </>
              ) : s.closedAt ? (
                'Deposited with the owner / bank'
              ) : (
                '—'
              )}
            </p>
            {r.closeNote ? <p className="small">Note: {r.closeNote}</p> : null}
            {r.handoverNote ? <p className="small">{r.handoverNote}</p> : null}
          </div>
        </div>
        <h3 className="doc-h mt-2">Transactions ({r.transactions.length})</h3>
        <table className="table dense">
          <thead>
            <tr>
              <th>Time</th>
              <th>Receipt</th>
              <th>Counter</th>
              <th>Mode</th>
              <th>Reference</th>
              <th className="ta-right">Amount</th>
            </tr>
          </thead>
          <tbody>
            {r.transactions.length ? (
              r.transactions.map((p) => (
                <tr key={`${p.receiptNo}-${p.mode}-${p.at}`}>
                  <td>{timeOf(p.at)}</td>
                  <td className="mono">{p.receiptNo}</td>
                  <td>{p.source}</td>
                  <td>{p.mode}</td>
                  <td className="small">{p.reference ?? ''}</td>
                  <td className={`ta-right ${p.kind === 'REFUND' ? 'text-danger' : ''}`}>
                    {p.kind === 'REFUND' ? '−' : ''}
                    {formatRupees(p.amount)}
                  </td>
                </tr>
              ))
            ) : (
              <tr>
                <td colSpan={6} className="muted">
                  No transactions
                </td>
              </tr>
            )}
          </tbody>
        </table>
        <SignBlock
          people={[
            ['Cashier', s.userName],
            ['Received by', s.handoverToName ?? ''],
            ['Verified by', s.verifiedByName ?? ''],
          ]}
        />
      </article>
    </>
  );
}
