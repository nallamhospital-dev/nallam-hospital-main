import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ShieldCheck } from 'lucide-react';
import { useState } from 'react';
import { fetchTwoStepSwitch, setTwoStepSwitch } from '@/shared/api/auth';
import { ApiRequestError } from '@/shared/api/http';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { useToast } from '@/shared/hooks/useToast';
import { Card } from '@/shared/ui/Card';
import { Field } from '@/shared/ui/Field';
import { PasswordInput } from '@/shared/ui/Input';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { Switch } from '@/shared/ui/Switch';
import { SessionLimitCard } from '../components/SessionLimitCard';
import { SettingsTabs } from '../components/SettingsTabs';
import { SignInRulesCard } from '../components/SignInRulesCard';

const SWITCH_KEY = ['settings', 'security', 'two-step'] as const;

function messageOf(error: unknown): string {
  return error instanceof ApiRequestError
    ? error.message
    : 'The server could not be reached. Check the network and try again.';
}

/**
 * Settings → Security, Super Admin only: the two-step sign-in switch (D-026) and sign-ins allowed
 * per user (D-046).
 */
export function SecuritySettingsPage() {
  const state = useQuery({
    queryKey: SWITCH_KEY,
    queryFn: ({ signal }) => fetchTwoStepSwitch(signal),
  });
  const [asking, setAsking] = useState<boolean | null>(null);
  const toast = useToast();

  return (
    <>
      <PageHeader subtitle="How staff sign in. Every change is recorded in the audit log." />
      <SettingsTabs />
      <Card title="Two-step sign-in">
        {state.isPending ? (
          <p className="muted">
            <Spinner dark /> Loading…
          </p>
        ) : state.isError ? (
          <Alert tone="danger">{messageOf(state.error)}</Alert>
        ) : !state.data.available ? (
          <Alert tone="info">
            Two-step sign-in is not used on this system (testing). Staff sign in with their password
            only.
          </Alert>
        ) : (
          <>
            <p className="muted">
              When on, the Owner and Admin type a 6-digit code from the authenticator app on their
              phone after the password. This stops anyone who learns their password.
            </p>
            <Switch
              checked={state.data.on}
              onChange={(on) => {
                setAsking(on);
              }}
            >
              Ask Owner and Admin for the phone code at sign-in
            </Switch>
            {state.data.on ? null : (
              <Alert tone="warning">
                Two-step sign-in is off. Owner and Admin sign in with the password only.
              </Alert>
            )}
          </>
        )}
      </Card>
      <SessionLimitCard />
      <SignInRulesCard />
      {asking === null ? null : (
        <ConfirmSwitch
          on={asking}
          onClose={() => {
            setAsking(null);
          }}
          onSaved={(on) => {
            setAsking(null);
            toast(
              on
                ? 'Two-step sign-in is on. It is asked at the next sign-in.'
                : 'Two-step sign-in is off from the next sign-in.',
            );
          }}
        />
      )}
    </>
  );
}

function ConfirmSwitch({
  on,
  onClose,
  onSaved,
}: {
  on: boolean;
  onClose: () => void;
  onSaved: (on: boolean) => void;
}) {
  const queryClient = useQueryClient();
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string>();
  const save = useMutation({
    mutationFn: () => setTwoStepSwitch(on, password),
    onSuccess: (state) => {
      queryClient.setQueryData(SWITCH_KEY, state);
      onSaved(state.on);
    },
    onError: (e) => {
      setPassword('');
      setError(messageOf(e));
    },
  });

  const submit = () => {
    if (!password) {
      setError('Enter your password.');
      return;
    }
    setError(undefined);
    save.mutate();
  };

  return (
    <Modal
      title={on ? 'Turn on two-step sign-in?' : 'Turn off two-step sign-in?'}
      size="sm"
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button variant="primary" busy={save.isPending} busyLabel="Saving…" onClick={submit}>
            {on ? 'Turn on' : 'Turn off'}
          </Button>
        </>
      }
    >
      <form
        className="card-body"
        noValidate
        onSubmit={(e) => {
          e.preventDefault();
          submit();
        }}
      >
        <div className="confirm">
          <div className="confirm-ic">
            <ShieldCheck aria-hidden="true" />
          </div>
          <div className="confirm-msg">
            {on
              ? 'From the next sign-in, the Owner and Admin will need the code from their phone. Anyone who has not set it up yet will be asked to do so.'
              : 'From the next sign-in, the Owner and Admin will sign in with the password only. Their phone set-up is kept, ready for when you turn it back on.'}
          </div>
        </div>
        {error ? <Alert tone="danger">{error}</Alert> : null}
        <Field label="Your password, to confirm" htmlFor="sw-pass">
          <PasswordInput
            id="sw-pass"
            autoComplete="current-password"
            maxLength={128}
            value={password}
            onChange={(e) => {
              setPassword(e.target.value);
            }}
          />
        </Field>
      </form>
    </Modal>
  );
}
