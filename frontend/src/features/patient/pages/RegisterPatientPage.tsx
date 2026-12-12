import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Info, UserPlus } from 'lucide-react';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, useNavigate } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { PATIENTS_KEY, registerPatient } from '../api';
import { PatientFields } from '../components/PatientFields';
import { emptyPatient, patientSchema, requestOf, type PatientForm } from '../schemas';

const FORM = 'patient-register';

/** Register Patient (demo patients.js renderNew), with the server's duplicate check (K04 §2). */
export function RegisterPatientPage() {
  const navigate = useNavigate();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [pending, setPending] = useState<PatientForm | null>(null);
  const {
    register,
    control,
    setValue,
    handleSubmit,
    formState: { errors },
  } = useForm<PatientForm>({ resolver: zodResolver(patientSchema), defaultValues: emptyPatient });

  const save = useMutation({
    mutationFn: ({ form, different }: { form: PatientForm; different: boolean }) =>
      registerPatient(requestOf(form), different),
    onSuccess: (p) => {
      setPending(null);
      void queryClient.invalidateQueries({ queryKey: PATIENTS_KEY });
      toast(`${p.fullName} registered — Patient ID ${p.uhid}.`, 'success');
      void navigate(`/patients/${String(p.id)}?new=1`);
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
          onSubmit={(e) =>
            void handleSubmit((form) => {
              save.mutate({ form, different: false });
            })(e)
          }
        >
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
          <div className="mt-2">
            <Alert tone="info">
              The registration fee is not switched on yet, so no fee is collected. It starts with
              billing (Phase 4).
            </Alert>
          </div>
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
