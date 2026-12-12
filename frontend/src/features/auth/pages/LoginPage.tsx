import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowRight, KeyRound, ShieldCheck, Smartphone, UserRound } from 'lucide-react';
import { useState } from 'react';
import { useForm, type FieldErrors } from 'react-hook-form';
import { Navigate, useLocation, useNavigate, useSearchParams } from 'react-router';
import { z } from 'zod';
import {
  fetchCsrfCookie,
  login,
  requiredStepPath,
  submitTwoStep,
  type LoginResponse,
} from '@/shared/api/auth';
import { clearSignOutReason } from '@/shared/hooks/signOut';
import { CURRENT_USER_KEY, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { safeRedirect } from '@/shared/lib/safeRedirect';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Field } from '@/shared/ui/Field';
import { Input, PasswordInput } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import { AuthLayout, MobileBrand } from '../components/AuthLayout';
import { codeOf, messageOf } from '../errors';

const passwordStepSchema = z.object({
  username: z.string().trim().min(1).max(64),
  password: z.string().min(1).max(128),
});
type PasswordStep = z.infer<typeof passwordStepSchema>;

/** The prototype's single message for empty fields. */
function missingFieldsMessage(errors: FieldErrors<PasswordStep>): string {
  if (errors.username && errors.password) return 'Enter your username and password.';
  return errors.username ? 'Enter your username.' : 'Enter your password.';
}

export interface SignOutNotice {
  reason?: string;
}

export function LoginPage() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const location = useLocation();
  const [params] = useSearchParams();
  const current = useCurrentUser();
  const [step, setStep] = useState<'password' | 'two-step'>('password');
  const [notice, setNotice] = useState<string | undefined>(
    (location.state as SignOutNotice | null)?.reason,
  );

  // The CSRF cookie must exist before the first POST.
  useQuery({ queryKey: ['auth', 'csrf'], queryFn: fetchCsrfCookie, staleTime: Infinity });

  const next = safeRedirect(params.get('next'));

  const finish = (response: LoginResponse) => {
    if (response.next === 'TWO_STEP') {
      setNotice(undefined);
      setStep('two-step');
      return;
    }
    clearSignOutReason();
    queryClient.setQueryData(CURRENT_USER_KEY, response.me);
    void queryClient.invalidateQueries({ queryKey: ['auth', 'csrf'] });
    void navigate(requiredStepPath(response.me) ?? next, { replace: true });
  };

  if (current.data) {
    return <Navigate to={requiredStepPath(current.data) ?? next} replace />;
  }

  return (
    <AuthLayout>
      {step === 'password' ? (
        <PasswordForm notice={notice} onDone={finish} />
      ) : (
        <TwoStepForm
          onDone={finish}
          onRestart={(reason) => {
            setNotice(reason);
            setStep('password');
          }}
        />
      )}
    </AuthLayout>
  );
}

function PasswordForm({
  notice,
  onDone,
}: {
  notice: string | undefined;
  onDone: (r: LoginResponse) => void;
}) {
  const [forgotOpen, setForgotOpen] = useState(false);
  const [formError, setFormError] = useState<string>();
  const {
    register,
    handleSubmit,
    resetField,
    formState: { errors },
  } = useForm<PasswordStep>({
    resolver: zodResolver(passwordStepSchema),
    shouldFocusError: true,
  });

  const signIn = useMutation({
    mutationFn: (v: PasswordStep) => login(v.username, v.password),
    onSuccess: onDone,
    onError: (error) => {
      setFormError(messageOf(error));
      // The password never stays in the box after a refusal.
      resetField('password');
    },
  });

  const onSubmit = handleSubmit(
    (values) => {
      setFormError(undefined);
      signIn.mutate(values);
    },
    (invalid) => {
      setFormError(missingFieldsMessage(invalid));
    },
  );

  return (
    <form className="login-card" noValidate onSubmit={(e) => void onSubmit(e)}>
      <MobileBrand />
      <div className="login-head">
        <h2>Sign in</h2>
        <p className="muted">Use your hospital staff account to continue.</p>
      </div>
      {formError ? (
        <Alert tone="danger">{formError}</Alert>
      ) : notice ? (
        <Alert tone="info">{notice}</Alert>
      ) : null}
      <Field label="Username" htmlFor="lg-user" invalid={Boolean(errors.username)}>
        <Input
          id="lg-user"
          icon={UserRound}
          autoComplete="username"
          autoCapitalize="off"
          spellCheck={false}
          placeholder="Enter your username"
          autoFocus
          maxLength={64}
          invalid={Boolean(errors.username)}
          {...register('username')}
        />
      </Field>
      <Field label="Password" htmlFor="lg-pass" invalid={Boolean(errors.password)}>
        <PasswordInput
          id="lg-pass"
          icon={KeyRound}
          autoComplete="current-password"
          placeholder="Enter your password"
          maxLength={128}
          invalid={Boolean(errors.password)}
          {...register('password')}
        />
      </Field>
      <div className="row-between">
        <span />
        <button
          type="button"
          className="link small"
          onClick={() => {
            setForgotOpen(true);
          }}
        >
          Forgot password?
        </button>
      </div>
      <Button
        type="submit"
        variant="primary"
        size="lg"
        block
        busy={signIn.isPending}
        busyLabel="Signing in…"
      >
        Sign in <ArrowRight aria-hidden="true" />
      </Button>
      <p className="login-secure">
        <ShieldCheck aria-hidden="true" /> Authorised hospital staff only. All activity is recorded.
      </p>
      {forgotOpen ? (
        <Modal
          title="Reset your password"
          size="sm"
          onClose={() => {
            setForgotOpen(false);
          }}
          footer={
            <Button
              variant="primary"
              onClick={() => {
                setForgotOpen(false);
              }}
            >
              OK
            </Button>
          }
        >
          <div className="confirm">
            <div className="confirm-ic">
              <KeyRound aria-hidden="true" />
            </div>
            <div className="confirm-msg">
              For security, passwords are reset by the hospital administrator. Please contact the
              hospital administrator (Super Admin) to receive a new password.
            </div>
          </div>
        </Modal>
      ) : null}
    </form>
  );
}

const codeSchema = z.object({
  answer: z
    .string()
    .trim()
    .regex(/^\d{6}$/, 'Enter the 6-digit code from your app.'),
});
const recoverySchema = z.object({
  answer: z
    .string()
    .trim()
    .min(10, 'Enter one of your recovery codes.')
    .max(32, 'Enter one of your recovery codes.'),
});
type Answer = { answer: string };

function TwoStepForm({
  onDone,
  onRestart,
}: {
  onDone: (r: LoginResponse) => void;
  onRestart: (reason?: string) => void;
}) {
  const [useRecovery, setUseRecovery] = useState(false);
  return useRecovery ? (
    <AnswerForm
      key="recovery"
      recovery
      onDone={onDone}
      onRestart={onRestart}
      onSwitch={() => {
        setUseRecovery(false);
      }}
    />
  ) : (
    <AnswerForm
      key="code"
      recovery={false}
      onDone={onDone}
      onRestart={onRestart}
      onSwitch={() => {
        setUseRecovery(true);
      }}
    />
  );
}

function AnswerForm({
  recovery,
  onDone,
  onRestart,
  onSwitch,
}: {
  recovery: boolean;
  onDone: (r: LoginResponse) => void;
  onRestart: (reason?: string) => void;
  onSwitch: () => void;
}) {
  const [formError, setFormError] = useState<string>();
  const {
    register,
    handleSubmit,
    resetField,
    formState: { errors },
  } = useForm<Answer>({ resolver: zodResolver(recovery ? recoverySchema : codeSchema) });

  const verify = useMutation({
    mutationFn: ({ answer }: Answer) =>
      submitTwoStep(recovery ? { recoveryCode: answer } : { code: answer }),
    onSuccess: onDone,
    onError: (error) => {
      const code = codeOf(error);
      // The password step expired (5 minutes) or the account was locked: start again.
      if (code === 'NOT_SIGNED_IN' || code === 'SESSION_EXPIRED') {
        onRestart('The sign-in took too long. Please enter your password again.');
        return;
      }
      if (code === 'ACCOUNT_LOCKED') {
        onRestart(messageOf(error));
        return;
      }
      setFormError(messageOf(error));
      resetField('answer');
    },
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(undefined);
    verify.mutate(values);
  });

  return (
    <form className="login-card" noValidate onSubmit={(e) => void onSubmit(e)}>
      <MobileBrand />
      <div className="login-head">
        <h2>Two-step sign-in</h2>
        <p className="muted">
          {recovery
            ? 'Enter one of the recovery codes you saved. Each code works only once.'
            : 'Enter the 6-digit code shown in the authenticator app on your phone.'}
        </p>
      </div>
      {formError ? <Alert tone="danger">{formError}</Alert> : null}
      <Field
        label={recovery ? 'Recovery code' : 'Code'}
        htmlFor="lg-code"
        error={errors.answer?.message}
      >
        <Input
          id="lg-code"
          icon={recovery ? KeyRound : Smartphone}
          autoComplete="one-time-code"
          inputMode={recovery ? 'text' : 'numeric'}
          autoCapitalize={recovery ? 'characters' : 'off'}
          spellCheck={false}
          placeholder={recovery ? 'XXXXX-XXXXX' : '6-digit code'}
          maxLength={recovery ? 32 : 6}
          autoFocus
          invalid={Boolean(errors.answer)}
          {...register('answer')}
        />
      </Field>
      <div className="row-between">
        <button
          type="button"
          className="link small"
          onClick={() => {
            onRestart();
          }}
        >
          Back to sign in
        </button>
        <button type="button" className="link small" onClick={onSwitch}>
          {recovery ? 'Use the code from my phone' : 'Use a recovery code'}
        </button>
      </div>
      <Button
        type="submit"
        variant="primary"
        size="lg"
        block
        busy={verify.isPending}
        busyLabel="Checking…"
      >
        Verify <ArrowRight aria-hidden="true" />
      </Button>
      <p className="login-secure">
        <ShieldCheck aria-hidden="true" /> Authorised hospital staff only. All activity is recorded.
      </p>
    </form>
  );
}
