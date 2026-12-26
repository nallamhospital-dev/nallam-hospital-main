import { useQuery } from '@tanstack/react-query';
import { Phone, UserRound, UsersRound } from 'lucide-react';
import {
  useWatch,
  type Control,
  type FieldErrors,
  type UseFormRegister,
  type UseFormSetValue,
} from 'react-hook-form';
import { Link } from 'react-router';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { checkDuplicates, showMobile, type PatientRow } from '../api';
import type { PatientForm } from '../schemas';

const BLOOD = ['', 'A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-'];
const GENDERS = [
  ['M', 'Male'],
  ['F', 'Female'],
  ['O', 'Other'],
] as const;

interface Props {
  register: UseFormRegister<PatientForm>;
  control: Control<PatientForm>;
  setValue: UseFormSetValue<PatientForm>;
  errors: FieldErrors<PatientForm>;
  /** Editing: the patient's own record is not a duplicate of itself. */
  excludeId?: number;
  /** Registering from another screen: pick the existing patient instead. */
  onUseExisting?: (patient: PatientRow) => void;
}

/** The demo's patient formHTML(): personal details, contact, and the duplicate warning. */
export function PatientFields({
  register,
  control,
  setValue,
  errors,
  excludeId,
  onUseExisting,
}: Props) {
  const [gender, dob, age, fullName, mobile] = useWatch({
    control,
    name: ['gender', 'dob', 'age', 'fullName', 'mobile'],
  });

  const err = (k: keyof PatientForm) => errors[k]?.message;

  return (
    <div className="pt-form">
      <div className="pt-section">
        <div className="pt-sec-h">
          <UserRound aria-hidden="true" />
          Personal details
        </div>
        <div className="form-grid">
          <Field
            className="col-8"
            label={
              <>
                Full name <span className="req">*</span>
              </>
            }
            htmlFor="pt-name"
            error={err('fullName')}
          >
            <Input
              id="pt-name"
              placeholder="As on ID proof"
              autoComplete="off"
              invalid={Boolean(errors.fullName)}
              {...register('fullName')}
            />
          </Field>
          <div className={errors.gender ? 'field col-4 has-error' : 'field col-4'}>
            <span className="label" id="pt-gender-label">
              Gender <span className="req">*</span>
            </span>
            <div className="seg seg-full" role="radiogroup" aria-labelledby="pt-gender-label">
              {GENDERS.map(([code, label]) => (
                <button
                  key={code}
                  type="button"
                  role="radio"
                  aria-checked={gender === code}
                  className={gender === code ? 'seg-btn active' : 'seg-btn'}
                  onClick={() => {
                    setValue('gender', code, { shouldValidate: true, shouldDirty: true });
                  }}
                >
                  {label}
                </button>
              ))}
            </div>
            {errors.gender ? <span className="field-error">{errors.gender.message}</span> : null}
          </div>
          <Field className="col-4" label="Date of birth" htmlFor="pt-dob" error={err('age')}>
            <Input
              id="pt-dob"
              type="date"
              invalid={Boolean(errors.age)}
              {...register('dob', {
                onChange: (e: { target: { value: string } }) => {
                  if (e.target.value) setValue('age', '');
                },
              })}
            />
          </Field>
          <Field
            className="col-2"
            label={
              <>
                or Age <span className="req">*</span>
              </>
            }
            htmlFor="pt-age"
          >
            <Input
              id="pt-age"
              type="number"
              min={0}
              max={120}
              placeholder="Years"
              {...register('age', {
                onChange: (e: { target: { value: string } }) => {
                  if (e.target.value) setValue('dob', '');
                },
              })}
            />
          </Field>
          <Field className="col-3" label="Blood group" htmlFor="pt-blood">
            <select id="pt-blood" className="input" {...register('bloodGroup')}>
              {BLOOD.map((b) => (
                <option key={b} value={b}>
                  {b || 'Not known'}
                </option>
              ))}
            </select>
          </Field>
          <Field
            className="col-3"
            label="Known allergies"
            htmlFor="pt-allergies"
            error={err('allergies')}
          >
            <Input id="pt-allergies" placeholder="e.g. Penicillin" {...register('allergies')} />
          </Field>
        </div>
      </div>
      <div className="pt-section">
        <div className="pt-sec-h">
          <Phone aria-hidden="true" />
          Contact
        </div>
        <div className="form-grid">
          <Field
            className="col-4"
            label={
              <>
                Mobile number <span className="req">*</span>
              </>
            }
            htmlFor="pt-mobile"
            error={err('mobile')}
          >
            <div className="input-prefix">
              <span>+91</span>
              <Input
                id="pt-mobile"
                inputMode="numeric"
                maxLength={10}
                placeholder="10-digit mobile"
                invalid={Boolean(errors.mobile)}
                {...register('mobile', { setValueAs: digitsOnly })}
              />
            </div>
          </Field>
          <Field
            className="col-4"
            label="Alternate number"
            htmlFor="pt-alt"
            error={err('altMobile')}
          >
            <Input
              id="pt-alt"
              inputMode="numeric"
              maxLength={10}
              placeholder="Optional"
              {...register('altMobile', { setValueAs: digitsOnly })}
            />
          </Field>
          <Field
            className="col-4"
            label={
              <>
                Email <span className="muted small">(for reports)</span>
              </>
            }
            htmlFor="pt-email"
            error={err('email')}
          >
            <Input id="pt-email" type="email" placeholder="Optional" {...register('email')} />
          </Field>
          <Field
            className="col-6"
            label="Guardian / attender"
            htmlFor="pt-guardian"
            error={err('guardianName')}
          >
            <Input id="pt-guardian" placeholder="Optional" {...register('guardianName')} />
          </Field>
          <Field className="col-6" label="Address" htmlFor="pt-address" error={err('address')}>
            <Input id="pt-address" placeholder="Door no., street, area" {...register('address')} />
          </Field>
          <Field className="col-3" label="City" htmlFor="pt-city" error={err('city')}>
            <Input id="pt-city" {...register('city')} />
          </Field>
          <Field className="col-3" label="Pincode" htmlFor="pt-pincode" error={err('pincode')}>
            <Input
              id="pt-pincode"
              inputMode="numeric"
              maxLength={6}
              {...register('pincode', { setValueAs: digitsOnly })}
            />
          </Field>
          <label className="switch col-6">
            <input type="checkbox" role="switch" {...register('whatsappConsent')} />
            WhatsApp messages allowed (reports, reminders)
          </label>
        </div>
      </div>
      <Duplicates
        fullName={fullName}
        mobile={mobile}
        dob={dob}
        age={age}
        {...(excludeId === undefined ? {} : { excludeId })}
        {...(onUseExisting ? { onUseExisting } : {})}
      />
    </div>
  );
}

function digitsOnly(value: unknown): string {
  return typeof value === 'string' ? value.replace(/\D/g, '') : '';
}

function Duplicates({
  fullName,
  mobile,
  dob,
  age,
  excludeId,
  onUseExisting,
}: {
  fullName: string;
  mobile: string;
  dob: string;
  age: string;
  excludeId?: number;
  onUseExisting?: (patient: PatientRow) => void;
}) {
  const key = useDebouncedValue({
    fullName: fullName.trim(),
    mobile: digitsOnly(mobile),
    dob,
    age,
  });
  const ready = key.fullName.length >= 2 || key.mobile.length === 10;
  const { data } = useQuery({
    queryKey: ['patients', 'duplicates', key, excludeId],
    enabled: ready,
    queryFn: ({ signal }) =>
      checkDuplicates(
        {
          fullName: key.fullName,
          mobile: key.mobile.length === 10 ? key.mobile : '',
          dob: key.dob || null,
          age: key.dob || !/^\d{1,3}$/.test(key.age) ? null : Number(key.age),
          ...(excludeId === undefined ? {} : { excludeId }),
        },
        signal,
      ),
  });
  const matches = ready ? (data ?? []).slice(0, 4) : [];
  if (!matches.length) return null;
  const strong = matches.some((m) => m.strong);
  return (
    <div className={strong ? 'alert alert-danger' : 'alert alert-warning'} role="status">
      <UsersRound aria-hidden="true" />
      <div>
        <strong>
          {strong
            ? 'This patient may already be registered'
            : 'Patients with the same mobile number or name'}
        </strong>
        <div className="dup-list">
          {matches.map(({ patient: p }) => (
            <div className="dup" key={p.id}>
              <div>
                <strong>{p.fullName}</strong> <span className="mono small">{p.uhid}</span>
                <div className="small">
                  {p.ageText} · {p.gender} · {showMobile(p.mobile)}
                </div>
              </div>
              {onUseExisting ? (
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => {
                    onUseExisting(p);
                  }}
                >
                  Use this patient
                </button>
              ) : (
                <Link className="btn btn-ghost btn-sm" to={`/patients/${String(p.id)}`}>
                  Open
                </Link>
              )}
            </div>
          ))}
        </div>
        <div className="small mt-1">
          Family members often share one number — register as new only if this is a different
          person.
        </div>
      </div>
    </div>
  );
}
