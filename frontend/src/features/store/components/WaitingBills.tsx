import { Link } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { Alert } from '@/shared/ui/Alert';

/** Stock on an undecided bill is on no shelf; without this line the screens only look empty. */
export function WaitingBills({ count }: { count: number | undefined }) {
  const { data: me } = useCurrentUser();
  if (!count) return null;
  return (
    <Alert tone="warning">
      <strong>
        {count} supplier {count === 1 ? 'bill is' : 'bills are'} waiting for the owner&apos;s
        approval.
      </strong>{' '}
      {count === 1 ? 'Its' : 'Their'} items come into stock only after that.{' '}
      {hasPermission(me, 'grn.approve.exceptional') ? (
        <Link to="/approvals">Open Approvals</Link>
      ) : hasPermission(me, 'grn.view') ? (
        <Link to="/grn">See Received Stock</Link>
      ) : null}
    </Alert>
  );
}
