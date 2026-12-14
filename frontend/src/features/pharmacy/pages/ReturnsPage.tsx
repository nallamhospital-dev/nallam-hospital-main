import { useQuery } from '@tanstack/react-query';
import { Undo2 } from 'lucide-react';
import { useNavigate } from 'react-router';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchRefundsDue, PHARMACY_KEY } from '../api';
import { SaleTable } from './SalesRegisterPage';

/**
 * Sales Returns (demo pharmacy.js returns): bills whose return or cancellation the owner approved
 * and whose money is still to be paid back. A new return starts from the bill itself.
 */
export function ReturnsPage() {
  const navigate = useNavigate();
  const due = useQuery({
    queryKey: [...PHARMACY_KEY, 'refunds-due'],
    queryFn: ({ signal }) => fetchRefundsDue(signal),
  });
  return (
    <>
      <PageHeader subtitle="Approved returns and cancellations waiting for the refund. To start a return, open the bill from Pharmacy Bills." />
      <section className="card">
        {!due.data ? (
          <Spinner dark />
        ) : due.data.length ? (
          <SaleTable
            rows={due.data}
            onOpen={(r) => {
              void navigate(`/pharmacy/bills/${String(r.id)}`);
            }}
          />
        ) : (
          <EmptyState icon={Undo2} title="No refunds waiting" />
        )}
      </section>
    </>
  );
}
