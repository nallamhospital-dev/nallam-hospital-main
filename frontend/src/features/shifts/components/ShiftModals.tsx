import { useMutation } from '@tanstack/react-query';
import { Check, Lock, Play } from 'lucide-react';
import { useState } from 'react';
import { ApiRequestError } from '@/shared/api/http';
import { formatRelative, formatRupees, formatDateTime } from '@/shared/lib/format';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import {
  answerHandover,
  closeShift,
  countTotal,
  startShift,
  toCount,
  type Count,
  type ShiftReport,
  type ShiftRow,
  type ShiftSetup,
} from '../api';
import { DenominationGrid } from './DenominationGrid';

function problem(error: unknown): string | null {
  if (!error) return null;
  return error instanceof ApiRequestError
    ? error.message
    : 'The server could not be reached. Check the network and try again.';
}

/** The demo's openStartShift(): count the drawer before the first bill. */
export function StartShiftModal({
  setup,
  counterHint,
  onClose,
  onDone,
}: {
  setup: ShiftSetup;
  counterHint: string;
  onClose: () => void;
  onDone: () => void;
}) {
  const toast = useToast();
  const [slot, setSlot] = useState(setup.currentSlot);
  const [count, setCount] = useState<Count>(() =>
    toCount(setup.suggestedFloat, setup.denominations),
  );
  const start = useMutation({
    mutationFn: () => startShift(slot, count),
    onSuccess: () => {
      toast(`Shift started with ${formatRupees(countTotal(count))} opening cash.`, 'success');
      onDone();
    },
  });
  const error = problem(start.error);
  return (
    <Modal
      title="Start your shift"
      subtitle={`${counterHint} · ${slot} shift`}
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            busy={start.isPending}
            onClick={() => {
              start.mutate();
            }}
          >
            <Play aria-hidden="true" />
            Start shift
          </Button>
        </>
      }
    >
      {error ? <Alert tone="danger">{error}</Alert> : null}
      <p className="muted mb-2">
        Count the cash in the drawer before your first bill.{' '}
        {setup.suggestedFrom ? (
          <>
            You accepted <strong>{formatRupees(setup.suggestedFloat)}</strong> from{' '}
            {setup.suggestedFrom}.
          </>
        ) : (
          <>
            Standard opening float is <strong>{formatRupees(setup.suggestedFloat)}</strong>.
          </>
        )}
      </p>
      <div className="field mb-2">
        <label htmlFor="shift-slot">Shift</label>
        <select
          id="shift-slot"
          className="input"
          value={slot}
          onChange={(e) => {
            setSlot(e.target.value);
          }}
        >
          {setup.slots.map((s) => (
            <option key={s.name}>{s.name}</option>
          ))}
        </select>
      </div>
      <DenominationGrid notes={setup.denominations} value={count} onChange={setCount} />
    </Modal>
  );
}

/** The demo's openHandover(): count what was handed over, then accept or reject. */
export function HandoverModal({
  shift,
  count,
  canAccept,
  onClose,
  onDone,
}: {
  shift: ShiftRow;
  count: Count;
  /** False while the receiver's own shift runs: the cash opens their next shift (D-043). */
  canAccept: boolean;
  onClose: () => void;
  onDone: () => void;
}) {
  const toast = useToast();
  const [note, setNote] = useState('');
  const answer = useMutation({
    mutationFn: (accept: boolean) => answerHandover(shift.id, accept, note),
    onSuccess: (_r, accept) => {
      if (accept) toast(`${formatRupees(shift.handoverAmount ?? 0)} accepted.`, 'success');
      else toast('Handover rejected. The cashier has been told to recount.', 'warning');
      onDone();
    },
  });
  const error = problem(answer.error);
  const notes = Object.entries(count).sort((a, b) => Number(b[0]) - Number(a[0]));
  return (
    <Modal
      title={`Cash handover from ${shift.userName}`}
      subtitle={`${shift.slotName} shift · closed ${shift.closedAt ? formatRelative(shift.closedAt) : ''}`}
      onClose={onClose}
      footer={
        <>
          <Button
            variant="danger"
            busy={answer.isPending}
            onClick={() => {
              answer.mutate(false);
            }}
          >
            Reject
          </Button>
          <Button
            variant="primary"
            busy={answer.isPending}
            disabled={!canAccept}
            onClick={() => {
              answer.mutate(true);
            }}
          >
            <Check aria-hidden="true" />
            Accept cash
          </Button>
        </>
      }
    >
      {error ? <Alert tone="danger">{error}</Alert> : null}
      {canAccept ? null : (
        <Alert tone="info">
          Your own shift is running. Close it first; then accept this cash and start your next shift
          with it.
        </Alert>
      )}
      <div className="handover-amt">
        <span>Amount handed over</span>
        <strong>{formatRupees(shift.handoverAmount ?? 0)}</strong>
      </div>
      <table className="table dense mt-2">
        <thead>
          <tr>
            <th>Note / coin</th>
            <th className="ta-right">Count</th>
            <th className="ta-right">Value</th>
          </tr>
        </thead>
        <tbody>
          {notes.map(([d, n]) => (
            <tr key={d}>
              <td>₹{d}</td>
              <td className="ta-right">{n}</td>
              <td className="ta-right">{formatRupees(Number(d) * n)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="muted small mt-2">
        Count the cash yourself. Accept only if it matches. If it does not, reject with the amount
        you counted — the cashier recounts and the owner is told.
      </p>
      <div className="field mt-2">
        <label htmlFor="handover-note">Note (required when rejecting)</label>
        <input
          id="handover-note"
          className="input"
          maxLength={200}
          placeholder="e.g. Counted ₹2,300 — ₹50 short"
          value={note}
          onChange={(e) => {
            setNote(e.target.value);
          }}
        />
      </div>
    </Modal>
  );
}

/** The demo's openClose(): count, check against expected, hand over. */
export function CloseShiftModal({
  report,
  setup,
  onClose,
  onDone,
}: {
  report: ShiftReport;
  setup: ShiftSetup;
  onClose: () => void;
  onDone: (id: number) => void;
}) {
  const toast = useToast();
  const [count, setCount] = useState<Count>({});
  const [to, setTo] = useState('');
  const [note, setNote] = useState('');
  const { shift, summary } = report;
  const cash = summary.byMode.find((m) => m.mode === 'CASH') ?? { in: 0, out: 0 };
  const counted = countTotal(count);
  const diff = Math.round((counted - summary.expectedCash) * 100) / 100;
  const close = useMutation({
    mutationFn: () =>
      closeShift(shift.id, {
        version: shift.version,
        count,
        handoverTo: to ? Number(to) : null,
        note,
      }),
    onSuccess: () => {
      toast('Shift closed. The owner has the summary.', 'success');
      onDone(shift.id);
    },
  });
  const error = problem(close.error);
  return (
    <Modal
      title="Close shift"
      subtitle={`${shift.slotName} · started ${formatDateTime(shift.startedAt)}`}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            busy={close.isPending}
            onClick={() => {
              close.mutate();
            }}
          >
            <Lock aria-hidden="true" />
            Close shift
          </Button>
        </>
      }
    >
      {error ? <Alert tone="danger">{error}</Alert> : null}
      <div className="grid grid-2">
        <div>
          <div className="section-title">1. Count the cash in the drawer</div>
          <DenominationGrid notes={setup.denominations} value={count} onChange={setCount} />
        </div>
        <div>
          <div className="section-title">2. Check</div>
          <div className="close-check">
            <div className="kv">
              <span>Opening cash</span>
              <strong>{formatRupees(shift.openingFloat)}</strong>
            </div>
            <div className="kv">
              <span>Cash collected</span>
              <strong>{formatRupees(cash.in)}</strong>
            </div>
            <div className="kv">
              <span>Cash refunded</span>
              <strong>−{formatRupees(cash.out)}</strong>
            </div>
            <div className="kv total">
              <span>Expected in drawer</span>
              <strong>{formatRupees(summary.expectedCash)}</strong>
            </div>
            <div className="kv">
              <span>Counted</span>
              <strong>{formatRupees(counted)}</strong>
            </div>
            <div className="kv total">
              <span>Difference</span>
              <strong className={diff === 0 ? 'text-success' : 'text-danger'}>
                {diff > 0 ? '+' : ''}
                {formatRupees(diff)}
              </strong>
            </div>
          </div>
          <p className="muted small mt-1">
            UPI / card / other {formatRupees(summary.online)} is not in the drawer — it is matched
            with the bank statement.
          </p>
          <div className="section-title mt-2">3. Hand over</div>
          <div className="field">
            <label htmlFor="close-to">Hand the cash to</label>
            <select
              id="close-to"
              className="input"
              value={to}
              onChange={(e) => {
                setTo(e.target.value);
              }}
            >
              <option value="">— Last shift of the day: deposit with the owner / bank —</option>
              {setup.handoverTo.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.name}
                </option>
              ))}
            </select>
          </div>
          <div className="field mt-1">
            <label htmlFor="close-note">
              Note{' '}
              <span className="muted small">
                (required if the difference is above {formatRupees(setup.tolerance)})
              </span>
            </label>
            <input
              id="close-note"
              className="input"
              maxLength={200}
              placeholder="Reason for any difference"
              value={note}
              onChange={(e) => {
                setNote(e.target.value);
              }}
            />
          </div>
        </div>
      </div>
    </Modal>
  );
}
