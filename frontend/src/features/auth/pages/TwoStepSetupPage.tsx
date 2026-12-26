import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Copy, Smartphone } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { useForm } from 'react-hook-form';
import { useNavigate } from 'react-router';
import { z } from 'zod';
import { confirmTwoStepSetup, startTwoStepSetup, type Me } from '@/shared/api/auth';
import { CURRENT_USER_KEY, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { Spinner } from '@/shared/ui/Spinner';
import { AuthCardPage } from '../components/AuthLayout';
import { codeOf, messageOf } from '../errors';

const confirmSchema = z.object({
  code: z
    .string()
    .trim()
    .regex(/^\d{6}$/, 'Enter the 6-digit code from your app.'),
});
type Confirm = z.infer<typeof confirmSchema>;

export function TwoStepSetupPage() {
  const me = useCurrentUser().data;
  const [done, setDone] = useState<{ codes: string[]; me: Me }>();

  if (me?.twoStepEnabled && !done) {
    return (
      <AuthCardPage title="Two-step sign-in">
        <div className="login-card">
          <div className="login-head">
            <h2>Two-step sign-in</h2>
          </div>
          <Alert tone="success">
            Two-step sign-in is already on for your account. To move it to a new phone, ask the
            hospital administrator to reset it.
          </Alert>
        </div>
      </AuthCardPage>
    );
  }

  return (
    <AuthCardPage title="Two-step sign-in">
      {done ? (
        <RecoveryCodes codes={done.codes} me={done.me} />
      ) : (
        <SetupForm
          onConfirmed={(codes, updated) => {
            setDone({ codes, me: updated });
          }}
        />
      )}
    </AuthCardPage>
  );
}

function SetupForm({ onConfirmed }: { onConfirmed: (codes: string[], me: Me) => void }) {
  const [formError, setFormError] = useState<string>();
  const setup = useMutation({ mutationFn: startTwoStepSetup });
  const started = useRef(false);
  const { mutate: start } = setup;

  // One secret per visit: a POST, so it must not run twice (StrictMode mounts twice in dev).
  useEffect(() => {
    if (started.current) return;
    started.current = true;
    start();
  }, [start]);

  const {
    register,
    handleSubmit,
    resetField,
    formState: { errors },
  } = useForm<Confirm>({ resolver: zodResolver(confirmSchema) });

  const confirm = useMutation({
    mutationFn: (v: Confirm) => confirmTwoStepSetup(v.code),
    onSuccess: (result) => {
      onConfirmed(result.recoveryCodes, result.me);
    },
    onError: (error) => {
      if (codeOf(error) === 'TWO_STEP_NOT_STARTED') {
        setFormError('The set-up expired. A new code has been made; scan it again.');
        start();
      } else {
        setFormError(messageOf(error));
      }
      resetField('code');
    },
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(undefined);
    confirm.mutate(values);
  });

  return (
    <form className="login-card login-card-wide" noValidate onSubmit={(e) => void onSubmit(e)}>
      <div className="login-head">
        <h2>Set up two-step sign-in</h2>
        <p className="muted">
          Your role needs a code from your phone each time you sign in. This keeps the account safe
          even if someone learns your password.
        </p>
      </div>
      {formError ? <Alert tone="danger">{formError}</Alert> : null}
      <ol className="setup-steps">
        <li>
          Install an authenticator app on your phone (Google Authenticator or Microsoft
          Authenticator).
        </li>
        <li>In the app, add an account and scan this code.</li>
        <li>Type the 6-digit code the app shows.</li>
      </ol>
      {setup.isPending ? (
        <p className="muted">
          <Spinner dark /> Preparing your code…
        </p>
      ) : setup.isError ? (
        <Alert tone="danger">{messageOf(setup.error)}</Alert>
      ) : setup.data ? (
        <div className="setup-qr">
          <img
            src={setup.data.qrImage}
            alt="QR code to add this account to your authenticator app"
          />
          <div>
            <span className="muted small">Cannot scan? Type this key in the app instead:</span>
            <code className="setup-key">{setup.data.manualKey}</code>
          </div>
        </div>
      ) : null}
      <Field label="Code from the app" htmlFor="ts-code" error={errors.code?.message}>
        <Input
          id="ts-code"
          icon={Smartphone}
          autoComplete="one-time-code"
          inputMode="numeric"
          placeholder="6-digit code"
          maxLength={6}
          invalid={Boolean(errors.code)}
          {...register('code')}
        />
      </Field>
      <Button
        type="submit"
        variant="primary"
        size="lg"
        block
        disabled={!setup.data}
        busy={confirm.isPending}
        busyLabel="Checking…"
      >
        Turn on two-step sign-in
      </Button>
    </form>
  );
}

function RecoveryCodes({ codes, me }: { codes: string[]; me: Me }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [copied, setCopied] = useState(false);

  return (
    <div className="login-card login-card-wide">
      <div className="login-head">
        <h2>Save your recovery codes</h2>
        <p className="muted">Two-step sign-in is now on.</p>
      </div>
      <Alert tone="warning">
        If you lose your phone, each of these codes lets you sign in once. Write them down or keep
        them somewhere safe now: they will not be shown again.
      </Alert>
      <ul className="recovery-codes" aria-label="Recovery codes">
        {codes.map((code) => (
          <li key={code}>{code}</li>
        ))}
      </ul>
      <div className="login-actions">
        <Button
          variant="secondary"
          size="lg"
          onClick={() => {
            void navigator.clipboard.writeText(codes.join('\n')).then(() => {
              setCopied(true);
            });
          }}
        >
          <Copy aria-hidden="true" /> {copied ? 'Copied' : 'Copy codes'}
        </Button>
        <Button
          variant="primary"
          size="lg"
          onClick={() => {
            queryClient.setQueryData(CURRENT_USER_KEY, me);
            void queryClient.invalidateQueries({ queryKey: ['auth', 'csrf'] });
            void navigate('/home', { replace: true });
          }}
        >
          I have saved them — continue
        </Button>
      </div>
    </div>
  );
}
