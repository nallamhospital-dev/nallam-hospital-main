import { Navigate, Outlet } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';

/** Hides a screen from roles without its permission; the API refuses them too (rule 5). */
export function RequirePermission(props: { code: string } | { anyOf: readonly string[] }) {
  const me = useCurrentUser().data;
  const codes = 'code' in props ? [props.code] : props.anyOf;
  return codes.some((c) => hasPermission(me, c)) ? (
    <Outlet />
  ) : (
    <Navigate to="/not-allowed" replace />
  );
}
