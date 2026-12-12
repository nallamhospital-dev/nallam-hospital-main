import { Navigate, Outlet } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';

/** Hides a screen from roles without its permission; the API refuses them too (rule 5). */
export function RequirePermission({ code }: { code: string }) {
  const me = useCurrentUser().data;
  return hasPermission(me, code) ? <Outlet /> : <Navigate to="/not-allowed" replace />;
}
