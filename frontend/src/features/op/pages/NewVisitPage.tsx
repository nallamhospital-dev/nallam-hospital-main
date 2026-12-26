import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Printer, Siren, Stethoscope, Ticket, UserRound } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router';
import { PatientPicker } from '@/features/billing/components/PatientPicker';
import { collectFee, fetchFee, FEE_KEY } from '@/features/payments/api';
import { PayPanel } from '@/features/payments/components/PayPanel';
import { EMPTY_PAY, partOf, type PayState } from '@/features/payments/pay';
import type { PatientRow } from '@/features/patient/api';
import { ShiftNotice } from '@/features/shifts/components/ShiftNotice';
import { useToast } from '@/shared/hooks/useToast';
import { formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  createVisit,
  fetchDoctorsToday,
  fetchFeePreview,
  OP_KEY,
  TYPE_LABEL,
  type Visit,
} from '../api';
import { errorText } from '@/shared/lib/errorText';

/**
 * New OP Visit (demo op.js newVisit): patient, doctor, the fee the rules decide, payment, token.
 * The fee is never typed: the server decides new, revisit, free follow-up or emergency (K05 §3).
 */
export function NewVisitPage() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [patient, setPatient] = useState<PatientRow | null>(null);
  const [doctorId, setDoctorId] = useState<number | null>(null);
  const [emergency, setEmergency] = useState(false);
  const [pay, setPay] = useState<PayState>(EMPTY_PAY);
  const [regPay, setRegPay] = useState<PayState>(EMPTY_PAY);
  const [issued, setIssued] = useState<Visit | null>(null);

  const doctors = useQuery({
    queryKey: [...OP_KEY, 'doctors-today'],
    queryFn: ({ signal }) => fetchDoctorsToday(signal),
  });
  const preview = useQuery({
    queryKey: [...OP_KEY, 'fee', patient?.id, doctorId, emergency],
    queryFn: ({ signal }) => fetchFeePreview(patient?.id ?? 0, doctorId ?? 0, emergency, signal),
    enabled: patient !== null && doctorId !== null,
  });
  const regFee = useQuery({ queryKey: FEE_KEY, queryFn: fetchFee, staleTime: 300_000 });
  const regDue = preview.data?.registrationFeeStatus === 'DUE';
  const fee = preview.data?.fee ?? 0;

  const payReg = useMutation({
    mutationFn: () => collectFee(patient?.id ?? 0, [partOf(regPay, regFee.data?.amount ?? 0)]),
    onSuccess: () => {
      toast('Registration fee received.', 'success');
      void preview.refetch();
    },
  });

  const save = useMutation({
    mutationFn: () =>
      createVisit({
        patientId: patient?.id ?? 0,
        doctorId: doctorId ?? 0,
        emergency,
        payment: fee > 0 ? [partOf(pay, fee)] : [],
      }),
    onSuccess: (v) => {
      setIssued(v);
      void queryClient.invalidateQueries({ queryKey: OP_KEY });
      toast(`Token ${v.token} issued.`, 'success');
    },
  });

  const reset = () => {
    setIssued(null);
    setPatient(null);
    setDoctorId(null);
    setEmergency(false);
    setPay(EMPTY_PAY);
    save.reset();
  };

  if (issued) {
    return (
      <>
        <PageHeader subtitle="The token is in the doctor's queue. Give the patient the OP sheet." />
        <section className="card">
          <div className="card-body token-issued">
            <div className="ti-label">Token</div>
            <div className="ti-token">{issued.token}</div>
            <div className="ti-sub">
              {issued.patientName} · {issued.uhid}
            </div>
            <div className="ti-meta">
              <span>
                {issued.doctorName}
                {issued.room ? ` · Room ${issued.room}` : ''}
              </span>
              <Badge tone="info">{TYPE_LABEL[issued.visitType]}</Badge>
              <span>
                {issued.fee > 0 ? `${formatRupees(issued.fee)} · ${issued.billNo ?? ''}` : 'No fee'}
              </span>
            </div>
            <div className="ti-meta mt-2">
              <Link className="btn btn-primary" to={`/op/visits/${String(issued.id)}/print?auto=1`}>
                <Printer aria-hidden="true" />
                Print OP sheet
              </Link>
              <Button onClick={reset}>New visit</Button>
            </div>
          </div>
        </section>
      </>
    );
  }

  return (
    <>
      <PageHeader subtitle="Register an outpatient visit: pick the patient and the doctor; the fee follows the hospital's rules." />
      <ShiftNotice />
      <div className="grid grid-3-1">
        <div className="col-stack">
          <section className="card">
            <header className="card-head">
              <h2>
                <UserRound className="ic-inline" aria-hidden="true" /> 1 · Patient
              </h2>
            </header>
            <div className="card-body">
              {patient ? (
                <div className="row-between">
                  <div>
                    <strong>{patient.fullName}</strong>
                    <span className="muted small">
                      {' '}
                      · {patient.uhid} · {patient.ageText} · {patient.mobile}
                    </span>
                  </div>
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => {
                      setPatient(null);
                    }}
                  >
                    Change
                  </Button>
                </div>
              ) : (
                <>
                  <PatientPicker onPick={setPatient} />
                  <p className="muted small mt-1">
                    New patient? <Link to="/patients/new">Register first</Link>.
                  </p>
                </>
              )}
            </div>
          </section>
          <section className="card">
            <header className="card-head">
              <h2>
                <Stethoscope className="ic-inline" aria-hidden="true" /> 2 · Doctor
              </h2>
              <label className="switch">
                <input
                  type="checkbox"
                  checked={emergency}
                  onChange={(e) => {
                    setEmergency(e.target.checked);
                  }}
                />
                <span>
                  <Siren className="ic-inline" aria-hidden="true" /> Emergency
                </span>
              </label>
            </header>
            <div className="card-body">
              {!doctors.data ? (
                <Spinner dark />
              ) : doctors.data.length === 0 ? (
                <Alert tone="info">No active doctors. Add one in Doctors, Beds &amp; Tariff.</Alert>
              ) : (
                <div className="doc-pick">
                  {doctors.data.map((d) => (
                    <button
                      key={d.id}
                      type="button"
                      className={[
                        'doc-opt',
                        doctorId === d.id ? 'active' : '',
                        d.availableToday ? '' : 'off',
                      ].join(' ')}
                      aria-pressed={doctorId === d.id}
                      onClick={() => {
                        setDoctorId(d.id);
                      }}
                    >
                      <div>
                        <strong>{d.name}</strong>
                        <small>
                          {d.departmentName}
                          {d.room ? ` · Room ${d.room}` : ''}
                        </small>
                        <div className="doc-opt-foot">
                          <span>
                            {d.availableToday ? (d.hoursToday ?? 'Today') : 'Not in OP today'}
                          </span>
                          <span className="muted">{d.waiting} waiting</span>
                        </div>
                      </div>
                    </button>
                  ))}
                </div>
              )}
            </div>
          </section>
        </div>
        <aside>
          <div className="sticky-side">
            <div className="summary-box">
              <h3>Visit</h3>
              <div className="summary-row">
                <span>Type</span>
                <b>{preview.data ? TYPE_LABEL[preview.data.visitType] : '—'}</b>
              </div>
              <div className="summary-row total">
                <span>Consultation fee</span>
                <span>{formatRupees(fee)}</span>
              </div>
              {preview.data?.note ? <div className="summary-note">{preview.data.note}</div> : null}
            </div>
            <section className="card mt-2">
              <div className="card-body">
                {preview.isError ? (
                  <Alert tone="danger">
                    {errorText(preview.error, 'Could not work out the fee.')}
                  </Alert>
                ) : null}
                {save.error ? (
                  <Alert tone="danger">{errorText(save.error, 'Could not save the visit.')}</Alert>
                ) : null}
                {regDue ? (
                  <>
                    <Alert tone="warning">
                      The registration fee is not paid yet. Take it first.
                    </Alert>
                    {payReg.error ? (
                      <Alert tone="danger">
                        {errorText(payReg.error, 'Could not take the fee.')}
                      </Alert>
                    ) : null}
                    <PayPanel
                      amount={regFee.data?.amount ?? 0}
                      label="Registration fee"
                      value={regPay}
                      onChange={setRegPay}
                    />
                    <Button
                      variant="primary"
                      block
                      busy={payReg.isPending}
                      onClick={() => {
                        payReg.mutate();
                      }}
                    >
                      Collect registration fee
                    </Button>
                  </>
                ) : (
                  <>
                    {fee > 0 ? (
                      <PayPanel amount={fee} label="Fee" value={pay} onChange={setPay} />
                    ) : null}
                    <Button
                      variant="primary"
                      size="lg"
                      block
                      disabled={!preview.data}
                      busy={save.isPending}
                      onClick={() => {
                        save.mutate();
                      }}
                    >
                      <Ticket aria-hidden="true" />
                      {fee > 0 ? 'Collect fee & issue token' : 'Issue token'}
                    </Button>
                  </>
                )}
              </div>
            </section>
          </div>
        </aside>
      </div>
    </>
  );
}
