import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Ban, Hourglass, IndianRupee, Plus, Printer, Undo2 } from 'lucide-react';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { LabVisitCard } from '@/features/lab/components/LabVisitCard';
import { PayPanel } from '@/features/payments/components/PayPanel';
import { EMPTY_PAY, partOf, type PayState } from '@/features/payments/pay';
import { ApiRequestError } from '@/shared/api/http';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Modal } from '@/shared/ui/Modal';
import { Spinner } from '@/shared/ui/Spinner';
import {
  BILLS_KEY,
  billKey,
  cancelBill,
  fetchBill,
  markCredit,
  payBill,
  refundBill,
  STATUS_LABEL,
  STATUS_TONE,
  type Bill,
} from '../api';

type Open = 'collect' | 'cancel' | 'refund' | 'credit' | null;

const CREDIT_LABEL: Record<string, string> = {
  PENDING: 'Credit waiting for approval',
  APPROVED: 'Credit approved',
  REJECTED: 'Credit refused',
  EMERGENCY: 'Emergency credit',
};

/** K07 §3: leave the balance unpaid as credit (owner approves) or emergency (owner is told). */
function CreditModal({ bill, onClose }: { bill: Bill; onClose: () => void }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [type, setType] = useState<'CREDIT' | 'EMERGENCY'>('CREDIT');
  const [reason, setReason] = useState('');
  const m = useMutation({
    mutationFn: () => markCredit(bill.id, type, reason),
    onSuccess: (b) => {
      queryClient.setQueryData(billKey(b.id), b);
      void queryClient.invalidateQueries({ queryKey: BILLS_KEY });
      toast(
        type === 'CREDIT'
          ? 'Credit sent for approval.'
          : 'Emergency credit recorded; the owner is told.',
        'info',
      );
      onClose();
    },
  });
  return (
    <Modal
      title={`Leave ${formatRupees(bill.balance)} unpaid · ${bill.billNo}`}
      subtitle="The balance can still be collected later from this bill."
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            busy={m.isPending}
            onClick={() => {
              m.mutate();
            }}
          >
            Save
          </Button>
        </>
      }
    >
      {problem(m.error) ? <Alert tone="danger">{problem(m.error)}</Alert> : null}
      <div className="seg mb-1" role="group" aria-label="Kind">
        {(
          [
            ['CREDIT', 'Credit (owner approves)'],
            ['EMERGENCY', 'Emergency (owner is told)'],
          ] as const
        ).map(([v, l]) => (
          <button
            key={v}
            type="button"
            className={type === v ? 'seg-btn active' : 'seg-btn'}
            aria-pressed={type === v}
            onClick={() => {
              setType(v);
            }}
          >
            {l}
          </button>
        ))}
      </div>
      <div className="field">
        <label htmlFor="credit-reason">
          Reason <span className="req">*</span>
        </label>
        <input
          id="credit-reason"
          className="input"
          maxLength={200}
          value={reason}
          onChange={(e) => {
            setReason(e.target.value);
          }}
        />
      </div>
    </Modal>
  );
}

const problem = (e: unknown) =>
  e instanceof ApiRequestError
    ? e.message
    : e
      ? 'The server could not be reached. Try again.'
      : null;

function MoneyModal({
  title,
  label,
  amount,
  action,
  refund = false,
  onClose,
  run,
}: {
  title: string;
  label: string;
  amount: number;
  action: string;
  refund?: boolean;
  onClose: () => void;
  run: (pay: PayState) => Promise<Bill>;
}) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [pay, setPay] = useState<PayState>(EMPTY_PAY);
  const m = useMutation({
    mutationFn: () => run(pay),
    onSuccess: (bill) => {
      queryClient.setQueryData(billKey(bill.id), bill);
      void queryClient.invalidateQueries({ queryKey: BILLS_KEY });
      toast(`${title}: done.`, 'success');
      onClose();
    },
  });
  return (
    <Modal
      title={title}
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            busy={m.isPending}
            onClick={() => {
              m.mutate();
            }}
          >
            {action} {formatRupees(amount)}
          </Button>
        </>
      }
    >
      {problem(m.error) ? <Alert tone="danger">{problem(m.error)}</Alert> : null}
      <PayPanel amount={amount} label={label} value={pay} onChange={setPay} refund={refund} />
    </Modal>
  );
}

function CancelModal({ bill, onClose }: { bill: Bill; onClose: () => void }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [reason, setReason] = useState('');
  const m = useMutation({
    mutationFn: () => cancelBill(bill.id, bill.version, reason),
    onSuccess: (b) => {
      queryClient.setQueryData(billKey(b.id), b);
      void queryClient.invalidateQueries({ queryKey: BILLS_KEY });
      toast(
        b.status === 'CANCEL_PENDING' ? 'Cancellation sent for approval.' : 'Bill cancelled.',
        'info',
      );
      onClose();
    },
  });
  return (
    <Modal
      title={`Cancel ${bill.billNo}`}
      subtitle="The Super Admin decides; an approved refund is paid back at the counter."
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Keep bill
          </Button>
          <Button
            variant="danger"
            busy={m.isPending}
            onClick={() => {
              m.mutate();
            }}
          >
            <Ban aria-hidden="true" />
            Request cancellation
          </Button>
        </>
      }
    >
      {problem(m.error) ? <Alert tone="danger">{problem(m.error)}</Alert> : null}
      <div className="field">
        <label htmlFor="cancel-reason">
          Reason <span className="req">*</span>
        </label>
        <input
          id="cancel-reason"
          className="input"
          maxLength={200}
          placeholder="e.g. ECG machine down"
          value={reason}
          onChange={(e) => {
            setReason(e.target.value);
          }}
        />
      </div>
    </Modal>
  );
}

/** One bill (demo billing-walkin.js renderBill): lines, payments and the actions allowed. */
export function BillPage() {
  const { id = '' } = useParams();
  const { data: me } = useCurrentUser();
  const queryClient = useQueryClient();
  const query = useQuery({ queryKey: billKey(id), queryFn: () => fetchBill(id) });
  const [open, setOpen] = useState<Open>(null);
  if (query.isError) {
    return query.error instanceof ApiRequestError && query.error.status === 404 ? (
      <EmptyState icon={Ban} title="Bill not found" />
    ) : (
      <Alert tone="danger">{problem(query.error)}</Alert>
    );
  }
  if (!query.data) return <Spinner dark />;
  const b = query.data;
  const canCollect = ['hbill.collect', 'op.bill'].some((c) => hasPermission(me, c));
  const canCancel = ['hbill.cancel.request', 'billing.walkin'].some((c) => hasPermission(me, c));
  const canGiveConsent = ['hbill.create', 'billing.walkin'].some((c) => hasPermission(me, c));
  const refundDue = b.paid - b.refunded;
  return (
    <>
      <div className="row-between mb-2">
        <div className="row">
          <Badge tone={STATUS_TONE[b.status]}>{STATUS_LABEL[b.status]}</Badge>
          <span className="muted small">
            {b.patient.name} · {b.patient.uhid} · {formatDateTime(b.createdAt)} · by {b.createdBy}
          </span>
        </div>
        <div className="row">
          {b.balance > 0 &&
          canCollect &&
          (b.status === 'UNPAID' || b.status === 'PARTIALLY_PAID') ? (
            <Button
              variant="primary"
              onClick={() => {
                setOpen('collect');
              }}
            >
              <IndianRupee aria-hidden="true" />
              Collect {formatRupees(b.balance)}
            </Button>
          ) : null}
          {b.balance > 0 &&
          !b.creditType &&
          canCancel &&
          (b.status === 'UNPAID' || b.status === 'PARTIALLY_PAID') ? (
            <Button
              variant="secondary"
              onClick={() => {
                setOpen('credit');
              }}
            >
              Leave unpaid
            </Button>
          ) : null}
          {b.status === 'REFUND_DUE' && canCollect ? (
            <Button
              variant="primary"
              onClick={() => {
                setOpen('refund');
              }}
            >
              <Undo2 aria-hidden="true" />
              Pay refund {formatRupees(refundDue)}
            </Button>
          ) : null}
          {canCancel && ['UNPAID', 'PARTIALLY_PAID', 'PAID'].includes(b.status) ? (
            <Button
              variant="danger"
              onClick={() => {
                setOpen('cancel');
              }}
            >
              <Ban aria-hidden="true" />
              Cancel / refund
            </Button>
          ) : null}
          <Link className="btn btn-secondary" to={`/billing/print/${String(b.id)}`}>
            <Printer aria-hidden="true" />
            Print bill
          </Link>
          <Link className="btn btn-ghost" to="/billing/new">
            <Plus aria-hidden="true" />
            New bill
          </Link>
        </div>
      </div>
      {b.creditStatus ? (
        <Alert tone={b.creditStatus === 'REJECTED' ? 'danger' : 'warning'}>
          {CREDIT_LABEL[b.creditStatus]} · “{b.creditReason ?? ''}”
        </Alert>
      ) : null}
      {b.status === 'DISCOUNT_PENDING' || b.status === 'CANCEL_PENDING' ? (
        <div className="alert alert-info mb-2">
          <Hourglass aria-hidden="true" />
          <div>
            {b.status === 'DISCOUNT_PENDING'
              ? `Discount of ${formatRupees(b.discount)} is waiting for the Super Admin · “${b.discountReason ?? ''}”`
              : `Cancellation is waiting for the Super Admin · “${b.cancelReason ?? ''}”`}
          </div>
        </div>
      ) : null}
      <div className="grid grid-3-1">
        <section className="card">
          <header className="card-head">
            <h2>{b.billNo} · Services</h2>
            {b.requestedBy === 'OUTSIDE' ? (
              <span className="tag tag-info">Outside Rx · {b.outsideDoctor}</span>
            ) : null}
            {b.requestedBy === 'DOCTOR' && b.doctor ? (
              <span className="tag tag-info">{b.doctor}</span>
            ) : null}
          </header>
          <div className="table-scroll">
            <table className="table dense">
              <thead>
                <tr>
                  <th>#</th>
                  <th>Service</th>
                  <th className="ta-right">Qty</th>
                  <th className="ta-right">Rate</th>
                  <th className="ta-right">Amount</th>
                </tr>
              </thead>
              <tbody>
                {b.lines.map((l) => (
                  <tr key={l.lineNo}>
                    <td>{l.lineNo}</td>
                    <td>
                      {l.name}
                      <div className="cell-sub">{l.group}</div>
                    </td>
                    <td className="ta-right">{l.qty}</td>
                    <td className="ta-right">{formatRupees(l.rate)}</td>
                    <td className="ta-right">{formatRupees(l.amount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
        <div className="summary-box">
          <h3>Totals</h3>
          <div className="summary-row">
            <span>Gross</span>
            <b>{formatRupees(b.gross)}</b>
          </div>
          {b.discount ? (
            <div className="summary-row">
              <span>Discount</span>
              <b>− {formatRupees(b.discount)}</b>
            </div>
          ) : null}
          <div className="summary-row total">
            <span>Payable</span>
            <span>{formatRupees(b.payable)}</span>
          </div>
          <div className="summary-row">
            <span>Paid</span>
            <b>{formatRupees(b.paid)}</b>
          </div>
          {b.refunded ? (
            <div className="summary-row">
              <span>Refunded</span>
              <b>{formatRupees(b.refunded)}</b>
            </div>
          ) : null}
          <div className="summary-row">
            <span>Balance</span>
            <b>{formatRupees(b.balance)}</b>
          </div>
        </div>
      </div>
      {b.lab ? (
        <LabVisitCard
          visit={b.lab}
          canGiveConsent={canGiveConsent}
          onChanged={(lab) => {
            queryClient.setQueryData(billKey(id), { ...b, lab });
          }}
        />
      ) : null}
      <section className="card mt-2">
        <header className="card-head">
          <h2>Payments &amp; refunds</h2>
        </header>
        <div className="table-scroll">
          <table className="table dense">
            <thead>
              <tr>
                <th>Receipt</th>
                <th>Date &amp; time</th>
                <th>Type</th>
                <th>Mode</th>
                <th>By</th>
                <th className="ta-right">Amount</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {b.payments.length ? (
                b.payments.map((p) => (
                  <tr key={`${p.receiptNo}-${p.mode}-${p.at}`}>
                    <td className="mono">{p.receiptNo}</td>
                    <td className="small">{formatDateTime(p.at)}</td>
                    <td>{p.kind === 'REFUND' ? 'Refund' : 'Payment'}</td>
                    <td>{p.mode}</td>
                    <td className="small">{p.by}</td>
                    <td className={`ta-right ${p.kind === 'REFUND' ? 'text-danger' : ''}`}>
                      {p.kind === 'REFUND' ? '−' : ''}
                      {formatRupees(p.amount)}
                    </td>
                    <td>
                      <Link className="btn btn-ghost btn-sm" to={`/receipts/${p.receiptNo}`}>
                        <Printer aria-hidden="true" />
                        Receipt
                      </Link>
                    </td>
                  </tr>
                ))
              ) : (
                <tr>
                  <td colSpan={7} className="muted">
                    No payments yet
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>
      {open === 'collect' ? (
        <MoneyModal
          title={`Collect · ${b.billNo}`}
          label="Balance due"
          amount={b.balance}
          action="Collect"
          onClose={() => {
            setOpen(null);
          }}
          run={(pay) => payBill(b.id, [partOf(pay, b.balance)])}
        />
      ) : null}
      {open === 'refund' ? (
        <MoneyModal
          title={`Pay refund · ${b.billNo}`}
          label="Refund amount"
          amount={refundDue}
          action="Pay refund"
          refund
          onClose={() => {
            setOpen(null);
          }}
          run={(pay) => refundBill(b.id, [partOf({ ...pay, tendered: '' }, refundDue)])}
        />
      ) : null}
      {open === 'credit' ? (
        <CreditModal
          bill={b}
          onClose={() => {
            setOpen(null);
          }}
        />
      ) : null}
      {open === 'cancel' ? (
        <CancelModal
          bill={b}
          onClose={() => {
            setOpen(null);
          }}
        />
      ) : null}
    </>
  );
}
