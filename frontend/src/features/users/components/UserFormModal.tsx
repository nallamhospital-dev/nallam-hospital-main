import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Save, UserPlus } from 'lucide-react';
import { useState } from 'react';
import {
  useForm,
  useWatch,
  type FieldErrors,
  type Resolver,
  type UseFormRegister,
} from 'react-hook-form';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Field } from '@/shared/ui/Field';
import { Input, PasswordInput } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import {
  createUser,
  updateUser,
  USERS_KEY,
  type Role,
  type UserAccount,
  type UserDetails,
} from '../api';
import { messageOf } from '../errors';
import { SignatureField } from './SignatureField';
import { editUserSchema, newUserSchema, type EditUserForm, type NewUserForm } from '../schemas';

interface Props {
  /** The account to edit; none for "Add user account". */
  user?: UserAccount;
  roles: readonly Role[];
  inUse: number;
  maxAccounts: number;
  onClose: () => void;
}

const MODAL_FORM = 'user-form';

function details(v: EditUserForm): UserDetails {
  return {
    fullName: v.fullName,
    phone: v.phone,
    roleId: Number(v.roleId),
    designation: v.designation,
    qualification: v.qualification,
    councilRegNo: v.councilRegNo,
    signatory: v.signatory,
  };
}

/** The demo's userForm(): same fields, wording and order; the server checks every rule again. */
export function UserFormModal({ user, roles, inUse, maxAccounts, onClose }: Props) {
  const me = useCurrentUser().data;
  const minLength = me?.passwordRules.minLength ?? 12;
  const editing = user !== undefined;
  const ownAccount = editing && user.id === me?.id;
  const queryClient = useQueryClient();
  const toast = useToast();
  const [formError, setFormError] = useState<string>();

  // The picker lists active roles; an account keeps showing its own role even if it was switched off.
  const choices = roles.filter((r) => r.active || r.id === user?.roleId);
  const firstChoice = choices.find((r) => !r.locked) ?? choices[0];

  const {
    register,
    handleSubmit,
    control,
    formState: { errors },
  } = useForm<NewUserForm>({
    // One form for both: editing simply has no username or password fields to check.
    resolver: (editing
      ? zodResolver(editUserSchema)
      : zodResolver(newUserSchema(minLength))) as unknown as Resolver<NewUserForm>,
    defaultValues: {
      fullName: user?.fullName ?? '',
      username: user?.username ?? '',
      phone: user?.phone ?? '',
      roleId: String(user?.roleId ?? firstChoice?.id ?? ''),
      designation: user?.designation ?? '',
      qualification: user?.qualification ?? '',
      councilRegNo: user?.councilRegNo ?? '',
      signatory: user?.signatory ?? false,
      temporaryPassword: '',
      confirm: '',
    },
  });
  const signatory = useWatch({ control, name: 'signatory' });

  const save = useMutation({
    mutationFn: (v: NewUserForm) =>
      editing
        ? updateUser(user.id, { ...details(v), version: user.version })
        : createUser({
            ...details(v),
            username: v.username,
            temporaryPassword: v.temporaryPassword,
          }),
    onSuccess: (saved) => {
      void queryClient.invalidateQueries({ queryKey: USERS_KEY });
      toast(editing ? 'User updated.' : `Account created for ${saved.fullName}.`);
      onClose();
    },
    onError: (error) => {
      setFormError(messageOf(error));
    },
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(undefined);
    save.mutate(values);
  });

  return (
    <Modal
      title={editing ? `Edit ${user.fullName}` : 'Add user account'}
      subtitle={
        editing
          ? `Account ${user.username}`
          : `${String(inUse)} of ${String(maxAccounts)} accounts in use`
      }
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" type="submit" form={MODAL_FORM} busy={save.isPending}>
            {editing ? <Save aria-hidden="true" /> : <UserPlus aria-hidden="true" />}
            {editing ? 'Save changes' : 'Create account'}
          </Button>
        </>
      }
    >
      <form id={MODAL_FORM} className="form-grid" noValidate onSubmit={(e) => void onSubmit(e)}>
        {formError ? (
          <div className="col-12">
            <Alert tone="danger">{formError}</Alert>
          </div>
        ) : null}
        <Field
          className="col-12"
          label={
            <>
              Full name <span className="req">*</span>
            </>
          }
          htmlFor="uf-name"
          error={errors.fullName?.message}
        >
          <Input
            id="uf-name"
            maxLength={100}
            autoFocus
            invalid={Boolean(errors.fullName)}
            {...register('fullName')}
          />
        </Field>
        <Field
          className="col-6"
          label={
            <>
              Username <span className="req">*</span>
            </>
          }
          htmlFor="uf-username"
          error={errors.username?.message}
          {...(editing ? { hint: 'A username never changes.' } : {})}
        >
          <Input
            id="uf-username"
            className="mono"
            autoComplete="off"
            placeholder="e.g. lab1"
            maxLength={20}
            readOnly={editing}
            invalid={Boolean(errors.username)}
            {...register('username', {
              setValueAs: (v: string) => v.toLowerCase().replace(/\s/g, ''),
            })}
          />
        </Field>
        <Field className="col-6" label="Phone" htmlFor="uf-phone" error={errors.phone?.message}>
          <Input
            id="uf-phone"
            placeholder="+91 90000 00000"
            maxLength={20}
            {...register('phone')}
          />
        </Field>
        <div className={errors.roleId ? 'field col-12 has-error' : 'field col-12'}>
          <label id="uf-role-label">
            Role <span className="req">*</span>
          </label>
          <div className="role-pick" role="radiogroup" aria-labelledby="uf-role-label">
            {choices.map((r) => (
              <label className="role-opt" key={r.id}>
                <input
                  type="radio"
                  value={String(r.id)}
                  disabled={ownAccount}
                  {...register('roleId')}
                />
                <span>
                  <strong>{r.name}</strong>
                  <small>{r.description}</small>
                </span>
              </label>
            ))}
          </div>
          {ownAccount ? <span className="field-hint">You cannot change your own role.</span> : null}
          {errors.roleId ? <span className="field-error">{errors.roleId.message}</span> : null}
        </div>
        <Field
          className="col-12"
          label="Designation"
          htmlFor="uf-designation"
          error={errors.designation?.message}
        >
          <Input
            id="uf-designation"
            placeholder="e.g. Pharmacist, Store Incharge"
            maxLength={60}
            {...register('designation')}
          />
        </Field>
        <Field
          className="col-6"
          label="Qualification"
          htmlFor="uf-qualification"
          hint="Printed on lab reports"
          error={errors.qualification?.message}
        >
          <Input
            id="uf-qualification"
            placeholder="e.g. MBBS, MD (Pathology) · DMLT"
            maxLength={100}
            invalid={Boolean(errors.qualification)}
            {...register('qualification')}
          />
        </Field>
        <Field
          className="col-6"
          label="Medical council reg. no."
          htmlFor="uf-reg"
          error={errors.councilRegNo?.message}
        >
          <Input
            id="uf-reg"
            placeholder="e.g. TNMC 61234"
            maxLength={40}
            invalid={Boolean(errors.councilRegNo)}
            {...register('councilRegNo')}
          />
        </Field>
        <label className="switch switch-desc col-12">
          <input
            type="checkbox"
            role="switch"
            aria-checked={signatory}
            {...register('signatory')}
          />
          <span>
            <strong>Authorised signatory for lab reports</strong>
            <small>
              Only signatories can verify, sign and amend reports. Give this to registered doctors
              (pathologist / MD) only.
            </small>
          </span>
        </label>
        {editing && signatory ? <SignatureField user={user} /> : null}
        {editing ? null : (
          <PasswordFields register={register} errors={errors} minLength={minLength} />
        )}
      </form>
    </Modal>
  );
}

function PasswordFields({
  register,
  errors,
  minLength,
}: {
  register: UseFormRegister<NewUserForm>;
  errors: FieldErrors<NewUserForm>;
  minLength: number;
}) {
  return (
    <>
      <Field
        className="col-6"
        label={
          <>
            Temporary password <span className="req">*</span>
          </>
        }
        htmlFor="uf-password"
        error={errors.temporaryPassword?.message}
      >
        <PasswordInput
          id="uf-password"
          autoComplete="new-password"
          maxLength={128}
          invalid={Boolean(errors.temporaryPassword)}
          {...register('temporaryPassword')}
        />
      </Field>
      <Field
        className="col-6"
        label={
          <>
            Confirm password <span className="req">*</span>
          </>
        }
        htmlFor="uf-confirm"
        error={errors.confirm?.message}
      >
        <PasswordInput
          id="uf-confirm"
          autoComplete="new-password"
          maxLength={128}
          invalid={Boolean(errors.confirm)}
          {...register('confirm')}
        />
      </Field>
      <p className="col-12 field-hint">
        At least {minLength} characters. Share the temporary password with the person directly; they
        must choose their own at first sign-in. Each person must use their own account — every
        action is recorded under it.
      </p>
    </>
  );
}
