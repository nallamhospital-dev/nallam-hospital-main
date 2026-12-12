import { MapPinOff } from 'lucide-react';
import { Link } from 'react-router';
import { EmptyState } from '@/shared/ui/EmptyState';

export function NotFoundPage() {
  return (
    <EmptyState
      icon={MapPinOff}
      title="Page not found"
      action={
        <Link className="btn btn-primary" to="/home">
          Go to Home
        </Link>
      }
    >
      The page you are looking for does not exist.
    </EmptyState>
  );
}
