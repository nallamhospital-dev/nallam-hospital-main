import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { KeyRound } from 'lucide-react';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { useNavigate } from 'react-router';
import { changePassword, requiredStepPath } from '@/shared/api/auth';
import { CURRENT_USER_KEY, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Field } from '@/shared/ui/Field';
import { PasswordInput } from '@/shared/ui/Input';
import { AuthCardPage } from '../components/AuthLayout';
import { messageOf } from '../errors';
import { changePasswordSchema, type ChangePassword } from '../schemas';

export function ChangePasswordPage() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const me = useCurrentUser().data;
  const forced = me?.stage === 'MUST_CHANGE_PASSWORD';
  const [formError, setFormError] = useState<string>();
  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<ChangePassword>({
    resolver: zodResolver(changePasswordSchema(me?.passwordRules.minLength ?? 12)),
  });

  const save = useMutation({
    mutationFn: (v: ChangePassword) => changePassword(v.currentPassword, v.newPassword),
    onSuccess: (updated) => {
      reset();
      queryClient.setQueryData(CURRENT_USER_KEY, updated);
      void queryClient.invalidateQueries({ queryKey: ['auth', 'csrf'] });
      void navigate(requiredStepPath(updated) ?? '/home', {
        replace: true,
        state: { saved: 'Your password has been changed.' },
      });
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
    <AuthCardPage title="Change password">
      <form className="login-card" noValidate onSubmit={(e) => void onSubmit(e)}>
        <div className="login-head">
          <h2>{forced ? 'Choose your own password' : 'Change password'}</h2>
          <p className="muted">
            {forced
              ? 'Before you start, replace the temporary password you were given.'
              : 'Your other sessions will be signed out.'}
          </p>
        </div>
        {formError ? <Alert tone="danger">{formError}</Alert> : null}
        <Field
          label={forced ? 'Temporary password' : 'Current password'}
          htmlFor="cp-current"
          error={errors.currentPassword?.message}
        >
          <PasswordInput
            id="cp-current"
            icon={KeyRound}
            autoComplete="current-password"
            maxLength={128}
            autoFocus
            invalid={Boolean(errors.currentPassword)}
            {...register('currentPassword')}
          />
        </Field>
        <Field
          label="New password"
          htmlFor="cp-new"
          hint={me?.passwordRules.description ?? ''}
          error={errors.newPassword?.message}
        >
          <PasswordInput
            id="cp-new"
            icon={KeyRound}
            autoComplete="new-password"
            maxLength={128}
            invalid={Boolean(errors.newPassword)}
            aria-describedby="cp-new-hint"
            {...register('newPassword')}
          />
        </Field>
        <Field
          label="Confirm new password"
          htmlFor="cp-confirm"
          error={errors.confirmPassword?.message}
        >
          <PasswordInput
            id="cp-confirm"
            icon={KeyRound}
            autoComplete="new-password"
            maxLength={128}
            invalid={Boolean(errors.confirmPassword)}
            {...register('confirmPassword')}
          />
        </Field>
        <div className="login-actions">
          {forced ? null : (
            <Button
              variant="secondary"
              size="lg"
              onClick={() => {
                void navigate(-1);
              }}
            >
              Cancel
            </Button>
          )}
          <Button
            type="submit"
            variant="primary"
            size="lg"
            block={forced}
            busy={save.isPending}
            busyLabel="Saving…"
          >
            Change password
          </Button>
        </div>
      </form>
    </AuthCardPage>
  );
}
