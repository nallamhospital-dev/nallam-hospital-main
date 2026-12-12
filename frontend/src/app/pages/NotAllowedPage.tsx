import { ShieldAlert } from 'lucide-react';
import { Link } from 'react-router';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { EmptyState } from '@/shared/ui/EmptyState';

/** The demo's "Access restricted" page; the server refuses the same request with 403 (rule 5). */
export function NotAllowedPage() {
  const role = useCurrentUser().data?.role.name;
  return (
    <EmptyState
      icon={ShieldAlert}
      title="You do not have access to this page"
      action={
        <Link className="btn btn-primary" to="/home">
          Go to Home
        </Link>
      }
    >
      {role ? (
        <>
          Your role (<strong>{role}</strong>) is not permitted to open this page. Ask the hospital
          administrator if you need it.
        </>
      ) : (
        'Ask the hospital administrator if you need it.'
      )}
    </EmptyState>
  );
}
