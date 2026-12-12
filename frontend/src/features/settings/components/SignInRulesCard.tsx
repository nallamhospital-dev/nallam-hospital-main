import { useQuery } from '@tanstack/react-query';
import { ApiRequestError } from '@/shared/api/http';
import { Alert } from '@/shared/ui/Alert';
import { Card } from '@/shared/ui/Card';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchSignInRules, SIGN_IN_RULES_KEY } from '../api';

const hours = (n: number) => `${String(n)} hour${n === 1 ? '' : 's'}`;

/** The sign-in numbers IT set at install; read-only here so one click cannot weaken them (D-030). */
export function SignInRulesCard() {
  const state = useQuery({
    queryKey: SIGN_IN_RULES_KEY,
    queryFn: ({ signal }) => fetchSignInRules(signal),
  });
  return (
    <Card title="Sign-in rules" sub="Set by IT when the system is installed" className="mt-2">
      {state.isPending ? (
        <p className="muted">
          <Spinner dark /> Loading…
        </p>
      ) : state.isError ? (
        <Alert tone="danger">
          {state.error instanceof ApiRequestError
            ? state.error.message
            : 'The server could not be reached. Check the network and try again.'}
        </Alert>
      ) : (
        <>
          <dl className="dl mb-2">
            <div>
              <dt>Signed out after no activity</dt>
              <dd>{state.data.idleMinutes} minutes</dd>
            </div>
            <div>
              <dt>Signed out after at most</dt>
              <dd>{hours(state.data.absoluteHours)}</dd>
            </div>
            <div>
              <dt>One computer at a time</dt>
              <dd>{state.data.singleSession ? 'Yes — a new sign-in ends the old one' : 'No'}</dd>
            </div>
            <div>
              <dt>Account locked after</dt>
              <dd>{state.data.lockoutAttempts} wrong passwords</dd>
            </div>
            <div>
              <dt>First lock lasts</dt>
              <dd>
                {state.data.lockoutBaseMinutes} minutes, longer each time, at most{' '}
                {hours(state.data.lockoutMaxHours)}
              </dd>
            </div>
            <div>
              <dt>Password length</dt>
              <dd>At least {state.data.passwordMinLength} characters</dd>
            </div>
            <div>
              <dt>Old passwords not reused</dt>
              <dd>Last {state.data.passwordHistory}</dd>
            </div>
          </dl>
          {state.data.productionStrength ? null : (
            <Alert tone="warning">
              These rules are relaxed for testing. They must be at full strength before real
              patients are entered.
            </Alert>
          )}
          <p className="field-hint">To change these, ask IT: they are changed on the server.</p>
        </>
      )}
    </Card>
  );
}
