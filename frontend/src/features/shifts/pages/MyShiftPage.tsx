import { useQuery, useQueryClient } from '@tanstack/react-query';
import { HandCoins, Lock, Play, Receipt, Sunrise } from 'lucide-react';
import { useState } from 'react';
import { useNavigate } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { formatRelative, formatRupees } from '@/shared/lib/format';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { COUNTER_LABEL, fetchCurrent, fetchMine, SHIFTS_KEY, timeOf } from '../api';
import { ModeTable } from '../components/ModeTable';
import { CloseShiftModal, HandoverModal, StartShiftModal } from '../components/ShiftModals';
import { ShiftTable } from './ShiftTable';

type Open = 'start' | 'close' | 'handover' | null;

/** My Shift (demo shifts.js renderMine): open with a float, see live collections, close. */
export function MyShiftPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { data: me } = useCurrentUser();
  const current = useQuery({ queryKey: [...SHIFTS_KEY, 'current'], queryFn: fetchCurrent });
  const mine = useQuery({ queryKey: [...SHIFTS_KEY, 'mine'], queryFn: fetchMine });
  const [open, setOpen] = useState<Open>(null);
  const refresh = () => {
    setOpen(null);
    void queryClient.invalidateQueries({ queryKey: SHIFTS_KEY });
  };
  const counterHint =
    COUNTER_LABEL[
      hasPermission(me, 'pharmacy.bill') && !hasPermission(me, 'hospital.closing')
        ? 'PHARMACY'
        : 'MAIN'
    ];

  const data = current.data;
  const report = data?.shift ?? null;
  const pending = data?.pendingHandover ?? null;
  const running = report?.shift.status === 'OPEN';
  const summary = report?.summary;
  const cashNet = summary?.byMode.find((m) => m.mode === 'CASH')?.net ?? 0;

  return (
    <>
      <PageHeader subtitle="Cash drawer for this shift — open with float, record live collections, and hand over with a note-by-note count." />
      {current.isError ? (
        <Alert tone="danger">
          {current.error instanceof ApiRequestError
            ? current.error.message
            : 'The server could not be reached. Check the network and try again.'}
        </Alert>
      ) : null}
      {!data ? (
        current.isError ? null : (
          <Spinner dark />
        )
      ) : (
        <>
          {pending ? (
            <div className="alert alert-warning mb-2">
              <HandCoins aria-hidden="true" />
              <div>
                <strong>
                  {pending.shift.userName} handed over{' '}
                  {formatRupees(pending.shift.handoverAmount ?? 0)}.
                </strong>{' '}
                {running
                  ? 'Close your running shift first, then count this cash and accept it for your next shift. If the amount is wrong, you can reject it now.'
                  : 'Count it and accept or reject before you start.'}
              </div>
              <Button
                variant="primary"
                size="sm"
                onClick={() => {
                  setOpen('handover');
                }}
              >
                {running ? 'Count' : <>Count &amp; accept</>}
              </Button>
            </div>
          ) : null}
          {!report || report.shift.status !== 'OPEN' ? (
            <section className="card shift-start">
              <div className="card-body">
                <div className="ss-icon">
                  <Sunrise aria-hidden="true" />
                </div>
                <div>
                  <h2>No shift in progress</h2>
                  <p className="muted">
                    Start your shift before taking any payment. Every bill and refund you handle is
                    added to it automatically.
                  </p>
                </div>
                <Button
                  variant="primary"
                  size="lg"
                  onClick={() => {
                    setOpen(pending ? 'handover' : 'start');
                  }}
                >
                  <Play aria-hidden="true" />
                  Start shift
                </Button>
              </div>
            </section>
          ) : (
            <>
              <section className="inv-zones mb-2" aria-label="Active shift totals">
                <ZoneCard
                  icon="cashNote"
                  tone="teal"
                  label="Expected Cash in Drawer"
                  value={formatRupees(summary?.expectedCash ?? 0)}
                  sub={`Opening ${formatRupees(report.shift.openingFloat)} + cash ${formatRupees(cashNet)}`}
                />
                <ZoneCard
                  icon="upiScan"
                  tone="navy"
                  label="UPI / Card / Other"
                  value={formatRupees(summary?.online ?? 0)}
                  sub="Digital settlements"
                />
                <ZoneCard
                  icon="posCart"
                  tone="info"
                  label="Payments Taken"
                  value={summary?.payments ?? 0}
                  sub={`${String(summary?.refunds ?? 0)} refund(s)`}
                />
                <ZoneCard
                  icon="closing"
                  tone="warn"
                  label="Shift Running For"
                  value={formatRelative(report.shift.startedAt).replace(' ago', '')}
                  sub={`${report.shift.slotName} · since ${timeOf(report.shift.startedAt)}`}
                />
              </section>
              <div className="grid grid-2">
                <section className="card">
                  <header className="card-head">
                    <h2>Collections by Mode</h2>
                  </header>
                  <div className="card-body">
                    {summary ? <ModeTable summary={summary} /> : null}
                  </div>
                </section>
                <section className="card">
                  <header className="card-head">
                    <h2>Transactions in This Shift</h2>
                    <span className="inv-cnt">{report.transactions.length}</span>
                  </header>
                  <div className="card-body tx-scroll">
                    {report.transactions.length ? (
                      <table className="table dense">
                        <tbody>
                          {report.transactions
                            .slice()
                            .reverse()
                            .map((p) => (
                              <tr key={`${p.receiptNo}-${p.mode}-${p.at}`}>
                                <td className="small">{timeOf(p.at)}</td>
                                <td>
                                  <span className="mono small">{p.receiptNo}</span>
                                  <div className="cell-sub">{p.source}</div>
                                </td>
                                <td>{p.mode}</td>
                                <td
                                  className={`ta-right strong mono ${p.kind === 'REFUND' ? 'text-danger' : ''}`}
                                >
                                  {p.kind === 'REFUND' ? '−' : ''}
                                  {formatRupees(p.amount)}
                                </td>
                              </tr>
                            ))}
                        </tbody>
                      </table>
                    ) : (
                      <EmptyState icon={Receipt} title="No payments yet" />
                    )}
                  </div>
                </section>
              </div>
              <div className="row-actions mt-2">
                <Button
                  variant="primary"
                  size="lg"
                  onClick={() => {
                    setOpen('close');
                  }}
                >
                  <Lock aria-hidden="true" />
                  Close shift &amp; hand over
                </Button>
              </div>
            </>
          )}
        </>
      )}
      <section className="inv-workbench card mt-2">
        <div className="inv-seg-header">
          <h2 className="inv-seg-title">My Recent Shifts</h2>
        </div>
        {mine.data ? (
          mine.data.length ? (
            <ShiftTable rows={mine.data} showCashier={false} />
          ) : (
            <EmptyState icon={Receipt} title="No shifts yet" />
          )
        ) : (
          <Spinner dark />
        )}
      </section>
      {open === 'start' && data ? (
        <StartShiftModal
          setup={data.setup}
          counterHint={counterHint}
          onClose={() => {
            setOpen(null);
          }}
          onDone={refresh}
        />
      ) : null}
      {open === 'handover' && pending ? (
        <HandoverModal
          shift={pending.shift}
          count={pending.count}
          canAccept={!running}
          onClose={() => {
            setOpen(null);
          }}
          onDone={refresh}
        />
      ) : null}
      {open === 'close' && report && data ? (
        <CloseShiftModal
          report={report}
          setup={data.setup}
          onClose={() => {
            setOpen(null);
          }}
          onDone={(id) => {
            refresh();
            void navigate(`/shifts/${String(id)}`);
          }}
        />
      ) : null}
    </>
  );
}
