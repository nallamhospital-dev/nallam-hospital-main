import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, Ban, History, Printer } from 'lucide-react';
import { useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { formatDate, formatDateTime, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  cancelVisit,
  fetchVisit,
  isOpen,
  OP_KEY,
  STATUS_LABEL,
  STATUS_TONE,
  TYPE_LABEL,
  visitKey,
  type CaseSheet,
} from '../api';
import { CaseSheetEditor } from '../components/CaseSheetEditor';
import { VitalChips } from '../components/VitalChips';

/** One OP visit (demo op.js visit workspace): who, which doctor, vitals, the case sheet. */
export function VisitPage() {
  const { id = '' } = useParams();
  const [params] = useSearchParams();
  const doctorParam = params.get('doctor');
  const doctorId = doctorParam ? Number(doctorParam) : null;
  const { data: me } = useCurrentUser();
  const toast = useToast();
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: visitKey(id),
    queryFn: ({ signal }) => fetchVisit(id, signal),
  });
  const [cancelling, setCancelling] = useState<string | null>(null);
  const cancel = useMutation({
    mutationFn: () => cancelVisit(Number(id), cancelling ?? ''),
    onSuccess: () => {
      setCancelling(null);
      void queryClient.invalidateQueries({ queryKey: OP_KEY });
      if (query.data?.visit.feeStatus === 'PAID')
        toast('Visit cancelled. The fee is not refunded yet: cancel its bill next.', 'warning');
      else toast('Visit cancelled.', 'success');
    },
  });

  if (query.isError)
    return <Alert tone="danger">{errorText(query.error, 'The visit could not be loaded.')}</Alert>;
  if (!query.data) return <Spinner dark />;
  const { visit: v, caseSheet, pastVisits } = query.data;
  const canSeeBill = ['hbill.view', 'billing.view'].some((c) => hasPermission(me, c));
  const canWrite =
    hasPermission(me, 'op.consult') && v.status === 'IN_CONSULTATION' && !caseSheet?.locked;

  return (
    <>
      <PageHeader
        actions={
          <>
            <Link
              className="btn btn-ghost"
              to={hasPermission(me, 'op.consult') ? '/op/queue' : '/op'}
            >
              <ArrowLeft aria-hidden="true" />
              Back
            </Link>
            <Link className="btn btn-secondary" to={`/op/visits/${id}/print`}>
              <Printer aria-hidden="true" />
              {caseSheet?.locked ? 'Print prescription' : 'Print OP sheet'}
            </Link>
            {hasPermission(me, 'op.cancel') &&
            ['WAITING', 'VITALS_DONE', 'NO_SHOW'].includes(v.status) ? (
              <Button
                variant="ghost"
                onClick={() => {
                  setCancelling('');
                }}
              >
                <Ban aria-hidden="true" />
                Cancel visit
              </Button>
            ) : null}
          </>
        }
      />
      <section className="visit-hero mb-2">
        <div className="vh-meta">
          <div>
            <small>Token</small>
            <span className="token-mid">{v.token}</span>
            <Badge tone={STATUS_TONE[v.status]}>{STATUS_LABEL[v.status]}</Badge>
          </div>
          <div>
            <small>Patient</small>
            <strong>{v.patientName}</strong>
            <span className="muted small">
              {v.uhid} · {v.age} {v.gender} · {v.mobile}
            </span>
            {v.allergies ? <Badge tone="danger">Allergy: {v.allergies}</Badge> : null}
          </div>
          <div>
            <small>Doctor</small>
            <strong>{v.doctorName}</strong>
            <span className="muted small">
              {v.departmentName}
              {v.room ? ` · Room ${v.room}` : ''}
            </span>
          </div>
          <div>
            <small>Visit</small>
            <strong>{TYPE_LABEL[v.visitType]}</strong>
            <span className="muted small">
              {v.fee > 0
                ? `${formatRupees(v.fee)} · ${v.billNo ?? ''} · ${v.feeStatus === 'PAID' ? 'Paid' : 'Pending'}`
                : 'No fee'}
            </span>
            <span className="muted small">{formatDateTime(v.createdAt)}</span>
          </div>
        </div>
        {v.vitals ? <VitalChips vitals={v.vitals} /> : null}
        {v.cancelReason ? (
          <Alert tone="warning">
            Cancelled: {v.cancelReason}
            {v.billId !== null && v.billNo ? (
              <>
                {' '}
                {v.feeStatus === 'PAID'
                  ? `The fee of ${formatRupees(v.fee)} is still paid on bill ${v.billNo}. To give it back, cancel that bill.`
                  : `The fee was billed on ${v.billNo}.`}{' '}
                {canSeeBill ? (
                  <Link to={`/billing/bills/${String(v.billId)}`}>Open the bill</Link>
                ) : (
                  'Ask Billing or Reception.'
                )}
              </>
            ) : null}
          </Alert>
        ) : null}
        {v.admitReason ? <Alert tone="info">Advised admission: {v.admitReason}</Alert> : null}
      </section>
      <div className="grid grid-3-1">
        <div className="col-stack">
          {canWrite ? (
            <CaseSheetEditor visitId={v.id} sheet={caseSheet} doctorId={doctorId} />
          ) : caseSheet ? (
            <SheetView sheet={caseSheet} />
          ) : (
            <section className="card">
              <div className="card-body muted">
                {hasPermission(me, 'op.consult') && isOpen(v.status)
                  ? 'Call the patient from the queue to start the case sheet.'
                  : 'No case sheet yet.'}
              </div>
            </section>
          )}
        </div>
        <aside>
          <section className="card">
            <header className="card-head">
              <h2>
                <History className="ic-inline" aria-hidden="true" /> Earlier visits
              </h2>
            </header>
            <div className="card-body">
              {pastVisits.length ? (
                <ul className="hist-list">
                  {pastVisits.map((p) => (
                    <li key={p.id}>
                      <Link to={`/op/visits/${String(p.id)}`}>
                        <div>
                          <strong>
                            {formatDate(p.businessDate)} · {p.token}
                          </strong>
                          <small>
                            {p.doctorName} · {TYPE_LABEL[p.visitType]} · {STATUS_LABEL[p.status]}
                          </small>
                        </div>
                      </Link>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="muted small">First visit.</p>
              )}
            </div>
          </section>
        </aside>
      </div>
      {cancelling !== null ? (
        <Modal
          title={`Cancel ${v.token}`}
          subtitle={
            v.feeStatus === 'PAID' && v.billNo
              ? `The visit leaves the queue. The fee of ${formatRupees(v.fee)} is refunded only when bill ${v.billNo} is cancelled too; this page then shows a link to it.`
              : 'The visit leaves the queue.'
          }
          onClose={() => {
            setCancelling(null);
          }}
          footer={
            <>
              <Button
                variant="ghost"
                onClick={() => {
                  setCancelling(null);
                }}
              >
                Keep visit
              </Button>
              <Button
                variant="danger"
                busy={cancel.isPending}
                disabled={!cancelling.trim()}
                onClick={() => {
                  cancel.mutate();
                }}
              >
                Cancel visit
              </Button>
            </>
          }
        >
          {cancel.error ? (
            <Alert tone="danger">{errorText(cancel.error, 'Could not cancel.')}</Alert>
          ) : null}
          <div className="field">
            <label htmlFor="cancel-reason">
              Reason <span className="req">*</span>
            </label>
            <input
              id="cancel-reason"
              className="input"
              maxLength={200}
              value={cancelling}
              onChange={(e) => {
                setCancelling(e.target.value);
              }}
            />
          </div>
        </Modal>
      ) : null}
    </>
  );
}

function SheetView({ sheet }: { sheet: CaseSheet }) {
  const rows = [
    ['Chief complaints', sheet.complaints],
    ['History', sheet.history],
    ['Examination', sheet.examination],
    ['Diagnosis', sheet.diagnosis],
    ['Advice', sheet.advice],
  ] as const;
  return (
    <section className="card">
      <header className="card-head">
        <h2>
          Case sheet{' '}
          {sheet.locked ? (
            <Badge tone="success">Completed</Badge>
          ) : (
            <Badge tone="warning">Draft</Badge>
          )}
        </h2>
      </header>
      <div className="card-body cs-read">
        <div className="cs-grid">
          {rows.map(([label, value]) => (
            <div key={label}>
              <div className="muted small">{label}</div>
              <p>{value ?? '—'}</p>
            </div>
          ))}
          <div>
            <div className="muted small">Follow-up</div>
            <p>{sheet.followUpDate ? formatDate(sheet.followUpDate) : '—'}</p>
          </div>
        </div>
        {sheet.prescription.length ? (
          <table className="table dense rx-table">
            <thead>
              <tr>
                <th>Medicine</th>
                <th>Dose</th>
                <th>Frequency</th>
                <th>Days</th>
                <th className="ta-right">Qty</th>
                <th>Instructions</th>
              </tr>
            </thead>
            <tbody>
              {sheet.prescription.map((l) => (
                <tr key={l.lineNo}>
                  <td className="strong">{l.itemName}</td>
                  <td>{l.dose}</td>
                  <td>{l.frequency}</td>
                  <td>{l.days}</td>
                  <td className="ta-right">{l.qty}</td>
                  <td>{l.instructions ?? ''}</td>
                </tr>
              ))}
            </tbody>
          </table>
        ) : null}
        {sheet.tests.length ? (
          <div className="mt-1">
            <div className="muted small">
              Tests{sheet.testBillNo ? ` · bill ${sheet.testBillNo}` : ''}
            </div>
            <div className="dx-chips">
              {sheet.tests.map((t) => (
                <span className="dx inv" key={t.lineNo}>
                  {t.name}
                </span>
              ))}
            </div>
          </div>
        ) : null}
      </div>
    </section>
  );
}
