import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Ban, Printer, Undo2, Wallet } from 'lucide-react';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { PayPanel } from '@/features/payments/components/PayPanel';
import { EMPTY_PAY, partOf, type PayState } from '@/features/payments/pay';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { formatDate, formatDateTime, formatRupees } from '@/shared/lib/format';
import { wholeOrZero, wholeProblem } from '@/shared/lib/wholeNumber';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { QuantityInput } from '@/shared/ui/QuantityInput';
import { Spinner } from '@/shared/ui/Spinner';
import {
  collectSale,
  DISPOSITIONS,
  fetchSale,
  PHARMACY_KEY,
  payRefund,
  requestCancel,
  requestReturn,
  saleKey,
  STATUS_LABEL,
  STATUS_TONE,
  type Sale,
} from '../api';

type Dialog = 'collect' | 'return' | 'cancel' | 'refund' | null;

/** One pharmacy bill (demo pharmacy.js bill view): lines, payments, returns and the next step. */
export function SalePage() {
  const { id = '' } = useParams();
  const { data: me } = useCurrentUser();
  const query = useQuery({ queryKey: saleKey(id), queryFn: ({ signal }) => fetchSale(id, signal) });
  const [dialog, setDialog] = useState<Dialog>(null);
  if (query.isError)
    return <Alert tone="danger">{errorText(query.error, 'The bill could not be loaded.')}</Alert>;
  if (!query.data) return <Spinner dark />;
  const s = query.data;
  const can = (code: string) => hasPermission(me, code);
  const returnable = s.lines.some((l) => l.qty > l.returnedQty);
  const close = () => {
    setDialog(null);
  };
  return (
    <>
      <PageHeader
        actions={
          <>
            <Link className="btn btn-secondary" to={`/pharmacy/print/${id}`}>
              <Printer aria-hidden="true" />
              Print
            </Link>
            {s.due > 0 &&
            (can('pharmacy.bill') || can('pharmacy.payment.collect')) &&
            s.status !== 'CANCEL_PENDING' ? (
              <Button
                variant="primary"
                onClick={() => {
                  setDialog('collect');
                }}
              >
                <Wallet aria-hidden="true" />
                Collect {formatRupees(s.due)}
              </Button>
            ) : null}
            {s.status === 'REFUND_DUE' && can('pharmacy.bill') ? (
              <Button
                variant="primary"
                onClick={() => {
                  setDialog('refund');
                }}
              >
                <Wallet aria-hidden="true" />
                Pay refund {formatRupees(s.refundDue)}
              </Button>
            ) : null}
            {s.status === 'PAID' && returnable && can('pharmacy.return.request') ? (
              <Button
                onClick={() => {
                  setDialog('return');
                }}
              >
                <Undo2 aria-hidden="true" />
                Return
              </Button>
            ) : null}
            {['UNPAID', 'PARTIALLY_PAID', 'PAID'].includes(s.status) &&
            !s.returns.length &&
            can('pharmacy.cancel.request') ? (
              <Button
                variant="ghost"
                onClick={() => {
                  setDialog('cancel');
                }}
              >
                <Ban aria-hidden="true" />
                Cancel bill
              </Button>
            ) : null}
          </>
        }
      />
      <section className="visit-hero mb-2">
        <div className="vh-meta">
          <div>
            <small>Bill</small>
            <strong className="mono">{s.billNo}</strong>
            <Badge tone={STATUS_TONE[s.status]}>{STATUS_LABEL[s.status]}</Badge>
          </div>
          <div>
            <small>Customer</small>
            <strong>{s.customerName}</strong>
            <span className="muted small">
              {[s.uhid, s.customerPhone].filter(Boolean).join(' · ') || 'Walk-in'}
            </span>
          </div>
          <div>
            <small>{s.channel === 'PRESCRIPTION' ? 'Prescription' : 'Counter sale'}</small>
            <strong>{s.doctorName ?? '—'}</strong>
            <span className="muted small">
              {formatDateTime(s.createdAt)} · {s.createdByName}
            </span>
          </div>
          <div>
            <small>Money</small>
            <strong>{formatRupees(s.total)}</strong>
            <span className="muted small">
              Paid {formatRupees(s.paid)}
              {s.refunded ? ` · refunded ${formatRupees(s.refunded)}` : ''}
              {s.due ? ` · due ${formatRupees(s.due)}` : ''}
            </span>
          </div>
        </div>
        {s.cancelReason ? <Alert tone="warning">Cancellation: {s.cancelReason}</Alert> : null}
      </section>
      <section className="card">
        <div className="table-scroll">
          <table className="table">
            <thead>
              <tr>
                <th>#</th>
                <th>Medicine</th>
                <th>Batch</th>
                <th className="ta-right">Qty</th>
                <th className="ta-right">MRP</th>
                <th className="ta-right">GST</th>
                <th className="ta-right">Amount</th>
                <th className="ta-right">Returned</th>
              </tr>
            </thead>
            <tbody>
              {s.lines.map((l) => (
                <tr key={l.id}>
                  <td>{l.lineNo}</td>
                  <td className="strong">{l.itemName}</td>
                  <td className="small">
                    {l.batchNo} · exp {formatDate(l.expiryDate)}
                  </td>
                  <td className="ta-right">{l.qty}</td>
                  <td className="ta-right">{formatRupees(l.mrp)}</td>
                  <td className="ta-right">{l.gstPct}%</td>
                  <td className="ta-right">{formatRupees(l.amount)}</td>
                  <td className="ta-right">{l.returnedQty || ''}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
      {s.returns.length ? (
        <section className="card mt-2">
          <header className="card-head">
            <h2>Returns</h2>
          </header>
          <div className="table-scroll">
            <table className="table">
              <thead>
                <tr>
                  <th>Return</th>
                  <th>Date</th>
                  <th>Reason</th>
                  <th className="ta-right">Amount</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {s.returns.map((r) => (
                  <tr key={r.id}>
                    <td className="mono">{r.returnNo}</td>
                    <td className="small">{formatDateTime(r.createdAt)}</td>
                    <td>
                      {r.reason}
                      {r.decisionNote ? <div className="cell-sub">{r.decisionNote}</div> : null}
                    </td>
                    <td className="ta-right">{formatRupees(r.amount)}</td>
                    <td>
                      <Badge
                        tone={
                          r.status === 'APPROVED'
                            ? 'success'
                            : r.status === 'REJECTED'
                              ? 'muted'
                              : 'warning'
                        }
                      >
                        {r.status === 'PENDING'
                          ? 'Waiting for approval'
                          : r.status === 'APPROVED'
                            ? 'Approved'
                            : 'Rejected'}
                      </Badge>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      ) : null}
      {dialog === 'collect' ? <CollectDialog sale={s} onClose={close} /> : null}
      {dialog === 'refund' ? <RefundDialog sale={s} onClose={close} /> : null}
      {dialog === 'return' ? <ReturnDialog sale={s} onClose={close} /> : null}
      {dialog === 'cancel' ? <CancelDialog sale={s} onClose={close} /> : null}
    </>
  );
}

function useSaleMutation<T>(
  sale: Sale,
  fn: (arg: T) => Promise<Sale>,
  done: string,
  onClose: () => void,
) {
  const toast = useToast();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: (s) => {
      queryClient.setQueryData(saleKey(sale.id), s);
      void queryClient.invalidateQueries({ queryKey: PHARMACY_KEY });
      toast(done, 'success');
      onClose();
    },
  });
}

function CollectDialog({ sale, onClose }: { sale: Sale; onClose: () => void }) {
  const [pay, setPay] = useState<PayState>(EMPTY_PAY);
  const m = useSaleMutation(
    sale,
    () => collectSale(sale.id, [partOf(pay, sale.due)]),
    'Payment received.',
    onClose,
  );
  return (
    <Modal
      title={`Collect · ${sale.billNo}`}
      onClose={onClose}
      footer={
        <Button
          variant="primary"
          busy={m.isPending}
          onClick={() => {
            m.mutate(undefined);
          }}
        >
          Collect {formatRupees(sale.due)}
        </Button>
      }
    >
      {m.error ? (
        <Alert tone="danger">{errorText(m.error, 'Could not take the payment.')}</Alert>
      ) : null}
      <PayPanel amount={sale.due} label="Due" value={pay} onChange={setPay} />
    </Modal>
  );
}

function RefundDialog({ sale, onClose }: { sale: Sale; onClose: () => void }) {
  const [pay, setPay] = useState<PayState>(EMPTY_PAY);
  const m = useSaleMutation(
    sale,
    () => payRefund(sale.id, partOf(pay, sale.refundDue)),
    'Refund paid.',
    onClose,
  );
  return (
    <Modal
      title={`Refund · ${sale.billNo}`}
      subtitle="Approved by the owner. Pay it back in one mode."
      onClose={onClose}
      footer={
        <Button
          variant="primary"
          busy={m.isPending}
          onClick={() => {
            m.mutate(undefined);
          }}
        >
          Pay {formatRupees(sale.refundDue)}
        </Button>
      }
    >
      {m.error ? (
        <Alert tone="danger">{errorText(m.error, 'Could not pay the refund.')}</Alert>
      ) : null}
      <PayPanel amount={sale.refundDue} label="Refund" value={pay} onChange={setPay} refund />
    </Modal>
  );
}

function ReturnDialog({ sale, onClose }: { sale: Sale; onClose: () => void }) {
  const [reason, setReason] = useState('');
  const [qty, setQty] = useState<Record<number, string>>({});
  const [where, setWhere] = useState<Record<number, string>>({});
  const m = useSaleMutation(
    sale,
    () =>
      requestReturn(
        sale.id,
        reason.trim(),
        sale.lines
          .filter((l) => wholeOrZero(qty[l.id] ?? '') > 0)
          .map((l) => ({
            saleLineId: l.id,
            qty: Number(qty[l.id]),
            disposition: where[l.id] ?? 'RESTOCK',
          })),
      ),
    'Return sent for approval.',
    onClose,
  );
  const any = Object.values(qty).some((n) => wholeOrZero(n) > 0);
  const wrongQty = sale.lines.some(
    (l) => wholeProblem(qty[l.id] ?? '0', 0, l.qty - l.returnedQty) !== null,
  );
  return (
    <Modal
      title={`Return · ${sale.billNo}`}
      subtitle="The owner approves; then stock comes back and the refund is paid here."
      size="lg"
      onClose={onClose}
      footer={
        <Button
          variant="primary"
          busy={m.isPending}
          disabled={!any || wrongQty || !reason.trim()}
          onClick={() => {
            m.mutate(undefined);
          }}
        >
          Send for approval
        </Button>
      }
    >
      {m.error ? (
        <Alert tone="danger">{errorText(m.error, 'Could not request the return.')}</Alert>
      ) : null}
      <table className="table dense">
        <thead>
          <tr>
            <th>Medicine</th>
            <th className="ta-right">Can return</th>
            <th>Qty</th>
            <th>Goes to</th>
          </tr>
        </thead>
        <tbody>
          {sale.lines.map((l) => {
            const left = l.qty - l.returnedQty;
            return (
              <tr key={l.id}>
                <td>
                  {l.itemName}
                  <div className="cell-sub">{l.batchNo}</div>
                </td>
                <td className="ta-right">{left}</td>
                <td>
                  <QuantityInput
                    label={`Return quantity of ${l.itemName}`}
                    min={0}
                    max={left}
                    disabled={left <= 0}
                    value={qty[l.id] ?? '0'}
                    onChange={(n) => {
                      setQty((s) => ({ ...s, [l.id]: n }));
                    }}
                  />
                </td>
                <td>
                  <select
                    className="input input-sm"
                    aria-label={`Where ${l.itemName} goes`}
                    value={where[l.id] ?? 'RESTOCK'}
                    onChange={(e) => {
                      setWhere((s) => ({ ...s, [l.id]: e.target.value }));
                    }}
                  >
                    {DISPOSITIONS.map(([v, label]) => (
                      <option key={v} value={v}>
                        {label}
                      </option>
                    ))}
                  </select>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <div className="field mt-1">
        <label htmlFor="ret-reason">
          Reason <span className="req">*</span>
        </label>
        <input
          id="ret-reason"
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

function CancelDialog({ sale, onClose }: { sale: Sale; onClose: () => void }) {
  const [reason, setReason] = useState('');
  const m = useSaleMutation(
    sale,
    () => requestCancel(sale.id, sale.version, reason.trim()),
    'Cancellation sent for approval.',
    onClose,
  );
  return (
    <Modal
      title={`Cancel ${sale.billNo}`}
      subtitle="Only on the day of the sale. The owner approves; all stock comes back and any money paid is refunded."
      onClose={onClose}
      footer={
        <Button
          variant="danger"
          busy={m.isPending}
          disabled={!reason.trim()}
          onClick={() => {
            m.mutate(undefined);
          }}
        >
          Request cancellation
        </Button>
      }
    >
      {m.error ? (
        <Alert tone="danger">{errorText(m.error, 'Could not request the cancellation.')}</Alert>
      ) : null}
      <div className="field">
        <label htmlFor="cancel-reason">
          Reason <span className="req">*</span>
        </label>
        <input
          id="cancel-reason"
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
