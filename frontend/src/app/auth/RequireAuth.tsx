import { Navigate, Outlet, useLocation } from 'react-router';
import { requiredStepPath } from '@/shared/api/auth';
import { signedOutOnRequest, signOutReason } from '@/shared/hooks/signOut';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { AppShell } from '../layout/AppShell';
import { IdleWatch } from './IdleWatch';

/**
 * Lets a route render only for a signed-in user, and keeps a half signed-in user on the step they
 * must finish (new password, then two-step set-up). The server enforces the same (STAGE_FULL).
 */
export function RequireAuth() {
  const location = useLocation();
  const { data: me, isPending, isError } = useCurrentUser();

  if (isPending) {
    return (
      <div className="boot" aria-busy="true">
        <div className="spinner spinner-lg" />
        <p>Loading Nallam HMS…</p>
      </div>
    );
  }
  if (isError) {
    return (
      <div className="boot boot-error" role="alert">
        <h2>Server not reachable</h2>
        <p className="muted">Check the network connection and reload the page.</p>
      </div>
    );
  }
  if (!me) {
    const next = location.pathname + location.search;
    const reason = signOutReason();
    return (
      <Navigate
        to={
          next === '/' || signedOutOnRequest()
            ? '/login'
            : `/login?next=${encodeURIComponent(next)}`
        }
        replace
        state={reason ? { reason } : null}
      />
    );
  }
  const required = requiredStepPath(me);
  if (required && location.pathname !== required) {
    return <Navigate to={required} replace />;
  }
  return (
    <>
      <IdleWatch idleMinutes={me.idleMinutes} />
      {/* A half signed-in user sees only the step they must finish, without menus. */}
      {me.stage === 'FULL' ? <AppShell me={me} /> : <Outlet />}
    </>
  );
}
