import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Save } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import {
  DAYS,
  DOCTORS_KEY,
  fetchDoctorLogins,
  MASTERS_KEY,
  messageOf,
  saveDoctor,
  type Department,
  type Doctor,
  type DoctorRequest,
} from '../api';
import { checkRate } from './rates';

const FORM = 'doctor-form';

function initial(d: Doctor | null, departments: Department[]): DoctorRequest {
  if (d) {
    return {
      name: d.name,
      departmentId: d.departmentId,
      qualification: d.qualification ?? '',
      registrationNo: d.registrationNo ?? '',
      room: d.room ?? '',
      phone: d.phone ?? '',
      feeNew: d.feeNew,
      feeRevisit: d.feeRevisit,
      ipVisitFee: d.ipVisitFee,
      days: d.days,
      start: d.start ?? '09:00',
      end: d.end ?? '13:00',
      userId: d.userId,
      active: d.active,
      version: d.version,
    };
  }
  return {
    name: 'Dr. ',
    departmentId: departments.find((x) => x.active)?.id ?? 0,
    qualification: '',
    registrationNo: '',
    room: '',
    phone: '',
    feeNew: '',
    feeRevisit: '',
    ipVisitFee: '',
    days: [1, 2, 3, 4, 5, 6],
    start: '09:00',
    end: '13:00',
    userId: null,
    active: true,
    version: 0,
  };
}

/** Problems the owner can fix before saving; the server checks all of them again. */
function problemOf(f: DoctorRequest): string | null {
  if (!f.name.replace(/^Dr\.?\s*/i, '').trim()) return 'Enter the doctor’s name.';
  if (!f.departmentId) return 'Choose a department.';
  for (const [label, value] of [
    ['New visit fee', f.feeNew],
    ['Revisit fee', f.feeRevisit],
    ['IP visit fee', f.ipVisitFee],
  ] as const) {
    const bad = checkRate(value);
    if (bad) return `${label}: ${bad}`;
  }
  if (!f.days.length) return 'Choose at least one OP day.';
  if (!(f.start < f.end)) return 'The OP start time must be before the end time.';
  return null;
}

/** Add or edit a doctor (demo clinical-masters.js edit()): fees, OP days and hours, linked login. */
export function DoctorFormModal({
  doctor,
  departments,
  onClose,
}: {
  doctor: Doctor | null;
  departments: Department[];
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [form, setForm] = useState<DoctorRequest>(() => initial(doctor, departments));
  const [problem, setProblem] = useState<string | null>(null);
  const logins = useQuery({
    queryKey: [...DOCTORS_KEY, 'logins'],
    queryFn: ({ signal }) => fetchDoctorLogins(signal),
  });
  const save = useMutation({
    mutationFn: (body: DoctorRequest) => saveDoctor(doctor ? doctor.id : null, body),
    onSuccess: () => {
      toast('Doctor saved.', 'success');
      void queryClient.invalidateQueries({ queryKey: MASTERS_KEY });
      onClose();
    },
  });
  const set = <K extends keyof DoctorRequest>(key: K, value: DoctorRequest[K]) => {
    setForm((f) => ({ ...f, [key]: value }));
  };
  const text = (key: 'name' | 'qualification' | 'registrationNo' | 'room', max: number) => (
    <Input
      id={`doc-${key}`}
      maxLength={max}
      value={form[key]}
      onChange={(e) => {
        set(key, e.target.value);
      }}
    />
  );
  const fee = (key: 'feeNew' | 'feeRevisit' | 'ipVisitFee') => (
    <Input
      id={`doc-${key}`}
      type="number"
      min="0"
      step="0.01"
      inputMode="decimal"
      value={form[key]}
      onChange={(e) => {
        set(key, e.target.value);
      }}
    />
  );
  const choices = departments.filter((x) => x.active || x.id === form.departmentId);
  const failure = problem ?? (save.isError ? messageOf(save.error) : null);

  return (
    <Modal
      title={doctor ? `Edit ${doctor.name}` : 'Add doctor'}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" type="submit" form={FORM} busy={save.isPending}>
            <Save aria-hidden="true" />
            Save
          </Button>
        </>
      }
    >
      <form
        id={FORM}
        className="form-grid"
        noValidate
        onSubmit={(e) => {
          e.preventDefault();
          const found = problemOf(form);
          setProblem(found);
          if (!found) save.mutate({ ...form, name: form.name.trim() });
        }}
      >
        {failure ? (
          <div className="col-12">
            <Alert tone="danger">{failure}</Alert>
          </div>
        ) : null}
        <Field className="col-6" label="Name" htmlFor="doc-name">
          {text('name', 100)}
        </Field>
        <Field className="col-6" label="Department" htmlFor="doc-dept">
          <select
            id="doc-dept"
            className="input"
            value={form.departmentId}
            onChange={(e) => {
              set('departmentId', Number(e.target.value));
            }}
          >
            {choices.map((x) => (
              <option key={x.id} value={x.id}>
                {x.name}
              </option>
            ))}
          </select>
        </Field>
        <Field className="col-6" label="Qualification" htmlFor="doc-qualification">
          {text('qualification', 100)}
        </Field>
        <Field className="col-3" label="Registration no." htmlFor="doc-registrationNo">
          {text('registrationNo', 40)}
        </Field>
        <Field className="col-3" label="OP room" htmlFor="doc-room">
          {text('room', 20)}
        </Field>
        <Field className="col-3" label="New visit fee" htmlFor="doc-feeNew">
          {fee('feeNew')}
        </Field>
        <Field className="col-3" label="Revisit fee" htmlFor="doc-feeRevisit">
          {fee('feeRevisit')}
        </Field>
        <Field className="col-6" label="IP visit fee" htmlFor="doc-ipVisitFee">
          {fee('ipVisitFee')}
        </Field>
        <div className="field col-6" role="group" aria-labelledby="doc-days">
          <span className="label" id="doc-days">
            OP days
          </span>
          <div className="row">
            {DAYS.map((label, i) => (
              <label className="check" key={label}>
                <input
                  type="checkbox"
                  checked={form.days.includes(i)}
                  onChange={(e) => {
                    set(
                      'days',
                      e.target.checked
                        ? [...form.days, i].sort((a, b) => a - b)
                        : form.days.filter((x) => x !== i),
                    );
                  }}
                />{' '}
                {label}
              </label>
            ))}
          </div>
        </div>
        <Field className="col-3" label="From" htmlFor="doc-start">
          <Input
            id="doc-start"
            type="time"
            value={form.start}
            onChange={(e) => {
              set('start', e.target.value);
            }}
          />
        </Field>
        <Field className="col-3" label="To" htmlFor="doc-end">
          <Input
            id="doc-end"
            type="time"
            value={form.end}
            onChange={(e) => {
              set('end', e.target.value);
            }}
          />
        </Field>
        <Field
          className="col-6"
          label="Linked login (Doctor role)"
          htmlFor="doc-login"
          hint="Only accounts whose role can consult are listed."
        >
          <select
            id="doc-login"
            className="input"
            value={form.userId ?? ''}
            onChange={(e) => {
              set('userId', e.target.value ? Number(e.target.value) : null);
            }}
          >
            <option value="">None</option>
            {doctor?.userId && !logins.data?.some((x) => x.id === doctor.userId) ? (
              <option value={doctor.userId}>{doctor.userName ?? 'Current login'}</option>
            ) : null}
            {(logins.data ?? []).map((x) => (
              <option key={x.id} value={x.id}>
                {x.name}
              </option>
            ))}
          </select>
        </Field>
        <div className="field col-6">
          <span className="label">Status</span>
          <label className="check mt-1">
            <input
              type="checkbox"
              checked={form.active}
              onChange={(e) => {
                set('active', e.target.checked);
              }}
            />{' '}
            Active — appears for new visits
          </label>
        </div>
      </form>
    </Modal>
  );
}
