import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Info, UserPlus } from 'lucide-react';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, useNavigate } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { useToast } from '@/shared/hooks/useToast';
import { useUnsavedGuard } from '@/shared/hooks/useUnsavedGuard';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { LeaveDialog } from '@/shared/ui/LeaveDialog';
import { FEE_KEY, fetchFee, registerWithFee } from '@/features/payments/api';
import { PayPanel } from '@/features/payments/components/PayPanel';
import { cashProblem, EMPTY_PAY, partOf, type PayState } from '@/features/payments/pay';
import { ShiftNotice } from '@/features/shifts/components/ShiftNotice';
import { formatRupees } from '@/shared/lib/format';
import { PATIENTS_KEY } from '../api';
import { PatientFields } from '../components/PatientFields';
import { emptyPatient, patientSchema, requestOf, type PatientForm } from '../schemas';

const FORM = 'patient-register';

/**
 * Register Patient (demo patients.js renderNew), with the server's duplicate check (K04 §2) and the
 * one-time registration fee (K04 §3): a cash role takes it here, in the same save; anyone else
 * registers and the fee stays due for the counter.
 */
export function RegisterPatientPage() {
  const navigate = useNavigate();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [pending, setPending] = useState<PatientForm | null>(null);
  const [collect, setCollect] = useState(true);
  const [pay, setPay] = useState<PayState>(EMPTY_PAY);
  const [tried, setTried] = useState(false);
  const fee = useQuery({ queryKey: FEE_KEY, queryFn: fetchFee });
  const amount = fee.data?.amount ?? 0;
  const takesFee = amount > 0 && fee.data?.canCollect === true && collect;
  const cashMissing = takesFee ? cashProblem(pay) : null;
  const {
    register,
    control,
    setValue,
    handleSubmit,
    formState: { errors, isDirty },
  } = useForm<PatientForm>({ resolver: zodResolver(patientSchema), defaultValues: emptyPatient });

  const guard = useUnsavedGuard(isDirty);

  const save = useMutation({
    mutationFn: ({ form, different }: { form: PatientForm; different: boolean }) =>
      registerWithFee(requestOf(form), different, takesFee ? [partOf(pay, amount)] : null),
    onSuccess: (p, { form }) => {
      setPending(null);
      guard.release();
      void queryClient.invalidateQueries({ queryKey: PATIENTS_KEY });
      toast(
        p.receiptNo
          ? `${form.fullName.trim()} registered — Patient ID ${p.uhid}. Fee receipt ${p.receiptNo}.`
          : `${form.fullName.trim()} registered — Patient ID ${p.uhid}.`,
        'success',
      );
      void navigate(`/patients/${String(p.patientId)}?new=1`);
    },
    onError: (error, { form }) => {
      if (error instanceof ApiRequestError && error.code === 'POSSIBLE_DUPLICATE') setPending(form);
    },
  });
  const failure =
    save.error &&
    !(save.error instanceof ApiRequestError && save.error.code === 'POSSIBLE_DUPLICATE')
      ? save.error
      : null;

  return (
    <div className="pt-new">
      <section className="card">
        <header className="card-head">
          <div>
            <h2>Register new patient</h2>
            <p className="muted small">
              A Patient ID (<span className="mono">NH-UH-……</span>) will be generated when you save.
            </p>
          </div>
        </header>
        <form
          id={FORM}
          className="card-body"
          noValidate
          onSubmit={(e) => {
            setTried(true);
            void handleSubmit((form) => {
              if (!cashMissing) save.mutate({ form, different: false });
            })(e);
          }}
        >
          <ShiftNotice />
          {failure ? (
            <Alert tone="danger">
              {failure instanceof ApiRequestError
                ? failure.message
                : 'The server could not be reached. Check the network and try again.'}
            </Alert>
          ) : null}
          <PatientFields
            register={register}
            control={control}
            setValue={setValue}
            errors={errors}
            onUseExisting={(p) => {
              void navigate(`/patients/${String(p.id)}`);
            }}
          />
          {amount > 0 ? (
            <div className="mt-2">
              <h3 className="section-title">Registration fee · {formatRupees(amount)}</h3>
              {fee.data?.canCollect ? (
                <>
                  <label className="switch mb-1">
                    <input
                      type="checkbox"
                      checked={collect}
                      onChange={(e) => {
                        setCollect(e.target.checked);
                      }}
                    />
                    <span>Collect the fee now (one time, first registration only)</span>
                  </label>
                  {collect ? (
                    <PayPanel
                      amount={amount}
                      label="Fee amount"
                      value={pay}
                      onChange={setPay}
                      cashRequired
                      cashError={tried ? cashMissing : null}
                    />
                  ) : (
                    <Alert tone="info">
                      The fee stays due and can be collected at the counter.
                    </Alert>
                  )}
                </>
              ) : (
                <Alert tone="info">
                  The fee will be due on the patient's profile; the billing counter collects it.
                </Alert>
              )}
            </div>
          ) : null}
        </form>
        <div className="pt-foot">
          <Link className="btn btn-ghost" to="/patients">
            Cancel
          </Link>
          <Button variant="primary" type="submit" form={FORM} busy={save.isPending && !pending}>
            <UserPlus aria-hidden="true" />
            Register patient
          </Button>
        </div>
      </section>
      <aside className="pt-aside card">
        <div className="card-body">
          <h3 className="section-title">How it works</h3>
          <ol className="pt-steps">
            <li>
              <strong>Enter details</strong>
              <span>Name, gender, age and mobile are required.</span>
            </li>
            <li>
              <strong>Check duplicates</strong>
              <span>The system warns if the mobile or name already exists.</span>
            </li>
            <li>
              <strong>Patient ID generated</strong>
              <span>One ID for every bill and visit.</span>
            </li>
            <li>
              <strong>Print patient card</strong>
              <span>Barcode card for quick lookup next visit.</span>
            </li>
          </ol>
        </div>
      </aside>
      <LeaveDialog
        guard={guard}
        message="This patient is not registered yet. What you typed will be lost."
      />
      {pending ? (
        <ConfirmDialog
          title="Register as a new patient?"
          icon={Info}
          message="A patient with the same mobile number, or the same name and age, is already registered. Register only if this is a different person."
          confirmLabel="Register as new"
          busy={save.isPending}
          onConfirm={() => {
            save.mutate({ form: pending, different: true });
          }}
          onCancel={() => {
            setPending(null);
          }}
        />
      ) : null}
    </div>
  );
}
