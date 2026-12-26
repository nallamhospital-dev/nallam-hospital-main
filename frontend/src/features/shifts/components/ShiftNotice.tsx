import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { Alert } from '@/shared/ui/Alert';
import { fetchCurrent, SHIFTS_KEY } from '../api';

/** Said before a form is filled in, because no payment can be taken without a running shift. */
export function ShiftNotice() {
  const { data: me } = useCurrentUser();
  const cashier = hasPermission(me, 'shift.own') && !hasPermission(me, 'shift.report');
  const current = useQuery({
    queryKey: [...SHIFTS_KEY, 'current'],
    queryFn: fetchCurrent,
    enabled: cashier,
  });
  if (!cashier || !current.data || current.data.shift?.shift.status === 'OPEN') return null;
  return (
    <Alert tone="warning">
      <strong>Your shift is not started.</strong> You cannot take a payment yet.{' '}
      <Link to="/shifts">Start your shift</Link> first.
    </Alert>
  );
}
