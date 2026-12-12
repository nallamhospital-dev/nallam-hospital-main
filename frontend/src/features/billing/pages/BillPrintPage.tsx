import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Plus, Printer } from 'lucide-react';
import { useEffect, useRef } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { usePrintProfile } from '@/shared/print/printProfile';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Spinner } from '@/shared/ui/Spinner';
import { billKey, fetchBill } from '../api';
import { BillPrint } from '../components/BillPrint';

/**
 * The printable bill. With ?auto=1 (straight after saving) the print dialog opens as soon as the
 * bill and the hospital details are on screen; both are usually cached, so it opens at once.
 */
export function BillPrintPage() {
  const { id = '' } = useParams();
  const [params] = useSearchParams();
  const { data: me } = useCurrentUser();
  const profile = usePrintProfile();
  const query = useQuery({ queryKey: billKey(id), queryFn: () => fetchBill(id) });
  const printed = useRef(false);
  const ready = query.data !== undefined && profile.ready;

  useEffect(() => {
    if (ready && params.get('auto') === '1' && !printed.current) {
      printed.current = true;
      window.print();
    }
  }, [ready, params]);

  if (query.isError) return <Alert tone="danger">The bill could not be loaded. Try again.</Alert>;
  if (!query.data) return <Spinner dark />;
  return (
    <>
      <div className="row mb-2 no-print">
        <Button
          variant="primary"
          onClick={() => {
            window.print();
          }}
        >
          <Printer aria-hidden="true" />
          Print
        </Button>
        <Link className="btn btn-secondary" to={`/billing/bills/${id}`}>
          <ArrowLeft aria-hidden="true" />
          Open bill
        </Link>
        <Link className="btn btn-ghost" to="/billing/new">
          <Plus aria-hidden="true" />
          New bill
        </Link>
      </div>
      <div className="pk-print">
        <BillPrint bill={query.data} printedBy={me?.fullName ?? ''} />
      </div>
    </>
  );
}
