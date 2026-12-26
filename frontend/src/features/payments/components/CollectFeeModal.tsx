import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check } from 'lucide-react';
import { useState } from 'react';
import { useNavigate } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { formatRupees } from '@/shared/lib/format';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import { Spinner } from '@/shared/ui/Spinner';
import { collectFee, FEE_KEY, fetchFee } from '../api';
import { cashProblem, EMPTY_PAY, partOf, type PayState } from '../pay';
import { PayPanel } from './PayPanel';

/** Collect a registration fee left due (K04 §3), then open its receipt. */
export function CollectFeeModal({
  patientId,
  patientName,
  onClose,
}: {
  patientId: number;
  patientName: string;
  onClose: () => void;
}) {
  const toast = useToast();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const fee = useQuery({ queryKey: FEE_KEY, queryFn: fetchFee });
  const [pay, setPay] = useState<PayState>(EMPTY_PAY);
  const [tried, setTried] = useState(false);
  const cashMissing = cashProblem(pay);
  const amount = fee.data?.amount ?? 0;
  const save = useMutation({
    mutationFn: () => collectFee(patientId, [partOf(pay, amount)]),
    onSuccess: (r) => {
      toast(`Registration fee received — receipt ${r.receiptNo ?? ''}.`, 'success');
      void queryClient.invalidateQueries({ queryKey: ['patients'] });
      if (r.receiptNo) void navigate(`/receipts/${r.receiptNo}`);
      onClose();
    },
  });
  return (
    <Modal
      title="Collect registration fee"
      subtitle={patientName}
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            busy={save.isPending}
            disabled={!amount}
            onClick={() => {
              setTried(true);
              if (!cashMissing) save.mutate();
            }}
          >
            <Check aria-hidden="true" />
            Collect {amount ? formatRupees(amount) : ''}
          </Button>
        </>
      }
    >
      {save.error ? (
        <Alert tone="danger">
          {save.error instanceof ApiRequestError
            ? save.error.message
            : 'The server could not be reached. Check the network and try again.'}
        </Alert>
      ) : null}
      {fee.data ? (
        amount ? (
          <PayPanel
            amount={amount}
            label="Fee amount"
            value={pay}
            onChange={setPay}
            cashRequired
            cashError={tried ? cashMissing : null}
          />
        ) : (
          <Alert tone="info">No registration fee is set, so there is nothing to collect.</Alert>
        )
      ) : (
        <Spinner dark />
      )}
    </Modal>
  );
}
