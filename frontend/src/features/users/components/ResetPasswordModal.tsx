import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Field } from '@/shared/ui/Field';
import { PasswordInput } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import { resetPassword, USERS_KEY, type UserAccount } from '../api';
import { messageOf } from '../errors';
import { resetPasswordSchema, type ResetPasswordForm } from '../schemas';

const FORM = 'reset-password-form';

/** The demo's resetPassword(): new temporary password twice; the person must change it at sign-in. */
export function ResetPasswordModal({ user, onClose }: { user: UserAccount; onClose: () => void }) {
  const minLength = useCurrentUser().data?.passwordRules.minLength ?? 12;
  const queryClient = useQueryClient();
  const toast = useToast();
  const [formError, setFormError] = useState<string>();
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<ResetPasswordForm>({ resolver: zodResolver(resetPasswordSchema(minLength)) });

  const save = useMutation({
    mutationFn: (v: ResetPasswordForm) => resetPassword(user.id, v.temporaryPassword),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: USERS_KEY });
      toast(`Password reset for ${user.fullName}.`);
      onClose();
    },
    onError: (error) => {
      setFormError(messageOf(error));
    },
  });
  const onSubmit = handleSubmit((v) => {
    setFormError(undefined);
    save.mutate(v);
  });

  return (
    <Modal
      title={`Reset password — ${user.fullName}`}
      subtitle={`Username ${user.username}`}
      size="sm"
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" type="submit" form={FORM} busy={save.isPending}>
            Reset password
          </Button>
        </>
      }
    >
      <form id={FORM} className="form-grid" noValidate onSubmit={(e) => void onSubmit(e)}>
        {formError ? (
          <div className="col-12">
            <Alert tone="danger">{formError}</Alert>
          </div>
        ) : null}
        <Field
          className="col-12"
          label="New password"
          htmlFor="rp-new"
          error={errors.temporaryPassword?.message}
        >
          <PasswordInput
            id="rp-new"
            autoComplete="new-password"
            maxLength={128}
            autoFocus
            invalid={Boolean(errors.temporaryPassword)}
            {...register('temporaryPassword')}
          />
        </Field>
        <Field
          className="col-12"
          label="Confirm password"
          htmlFor="rp-confirm"
          error={errors.confirm?.message}
        >
          <PasswordInput
            id="rp-confirm"
            autoComplete="new-password"
            maxLength={128}
            invalid={Boolean(errors.confirm)}
            {...register('confirm')}
          />
        </Field>
        <p className="col-12 field-hint">
          At least {minLength} characters. Give it to the person directly. They will choose their
          own password at the next sign-in, and their open sessions end now.
        </p>
      </form>
    </Modal>
  );
}
