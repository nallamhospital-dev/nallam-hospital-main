import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { CalendarX } from 'lucide-react';
import { useState } from 'react';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { formatDate } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { batchAction, fetchShelf, problem, STORE_KEY, ymd, type BatchRow } from '../api';
import { WaitingBills } from '../components/WaitingBills';

type Act = 'quarantine' | 'release' | 'write-off' | 'supplier-return';
const TITLE: Record<Act, string> = {
  quarantine: 'Quarantine batch',
  release: 'Release batch',
  'write-off': 'Write off expired batch',
  'supplier-return': 'Return to supplier',
};

function ActModal({
  act,
  batch,
  name,
  onClose,
}: {
  act: Act;
  batch: BatchRow;
  name: string;
  onClose: () => void;
}) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [reason, setReason] = useState('');
  const [qty, setQty] = useState(String(batch.qty));
  const save = useMutation({
    mutationFn: () =>
      batchAction(
        batch.batchId,
        act,
        act === 'write-off' ? undefined : { reason, qty: Number(qty) },
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: STORE_KEY });
      toast(`${TITLE[act]}: done.`, 'success');
      onClose();
    },
  });
  return (
    <Modal
      title={`${TITLE[act]} · ${name}`}
      subtitle={`Batch ${batch.batchNo} · ${String(batch.qty)} in store`}
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant={act === 'release' ? 'primary' : 'danger'}
            busy={save.isPending}
            onClick={() => {
              save.mutate();
            }}
          >
            {TITLE[act]}
          </Button>
        </>
      }
    >
      {problem(save.error) ? <Alert tone="danger">{problem(save.error)}</Alert> : null}
      {act === 'write-off' ? (
        <p>
          All {batch.qty} left of this expired batch leave the store. This is recorded in Stock
          History.
        </p>
      ) : (
        <div className="form-grid">
          {act === 'supplier-return' ? (
            <div className="field col-4">
              <label htmlFor="ba-qty">Quantity</label>
              <input
                id="ba-qty"
                className="input"
                type="number"
                min={1}
                max={batch.qty}
                value={qty}
                onChange={(e) => {
                  setQty(e.target.value);
                }}
              />
            </div>
          ) : null}
          <div className="field col-8">
            <label htmlFor="ba-reason">
              Reason <span className="req">*</span>
            </label>
            <input
              id="ba-reason"
              className="input"
              maxLength={200}
              value={reason}
              onChange={(e) => {
                setReason(e.target.value);
              }}
            />
          </div>
        </div>
      )}
    </Modal>
  );
}

/** Expiry & Batches (demo batches.js): every store batch by expiry, with its actions. */
export function BatchesPage() {
  const { data: me } = useCurrentUser();
  const manage = hasPermission(me, 'batch.manage');
  const shelf = useQuery({
    queryKey: [...STORE_KEY, 'shelf', 'CENTRAL_STORE'],
    queryFn: () => fetchShelf('CENTRAL_STORE'),
  });
  const [open, setOpen] = useState<{ act: Act; batch: BatchRow; name: string } | null>(null);
  const [today] = useState(() => ymd(new Date()));
  const [warn] = useState(() => ymd(new Date(Date.now() + 90 * 86_400_000)));
  const rows = (shelf.data?.items ?? [])
    .flatMap((i) => i.batches.map((b) => ({ ...b, name: i.name })))
    .sort((a, b) => (a.expiryDate ?? '9999').localeCompare(b.expiryDate ?? '9999'));
  return (
    <>
      <PageHeader subtitle="Store batches by expiry. Quarantined batches are never sent or sold; expired ones are written off here." />
      <WaitingBills count={shelf.data?.waitingBills} />
      <section className="inv-workbench card">
        {!shelf.data ? (
          <Spinner dark />
        ) : rows.length ? (
          <div className="table-scroll">
            <table className="table dense">
              <thead>
                <tr>
                  <th>Item</th>
                  <th>Batch</th>
                  <th>Expiry</th>
                  <th className="ta-right">In store</th>
                  <th>State</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {rows.map((b) => {
                  const expired = b.expiryDate != null && b.expiryDate <= today;
                  const soon = !expired && b.expiryDate != null && b.expiryDate <= warn;
                  return (
                    <tr key={b.batchId}>
                      <td>{b.name}</td>
                      <td className="mono">{b.batchNo}</td>
                      <td>{b.expiryDate ? formatDate(b.expiryDate) : '—'}</td>
                      <td className="ta-right">{b.qty}</td>
                      <td>
                        {expired ? (
                          <Badge tone="danger">Expired</Badge>
                        ) : soon ? (
                          <Badge tone="warning">Expiring</Badge>
                        ) : (
                          <Badge tone="success">Good</Badge>
                        )}
                        {b.quarantined ? <Badge tone="purple">Quarantined</Badge> : null}
                      </td>
                      <td className="ta-right">
                        {manage ? (
                          <>
                            {expired ? (
                              <Button
                                variant="danger"
                                size="sm"
                                onClick={() => {
                                  setOpen({ act: 'write-off', batch: b, name: b.name });
                                }}
                              >
                                Write off
                              </Button>
                            ) : null}
                            <Button
                              variant="ghost"
                              size="sm"
                              onClick={() => {
                                setOpen({
                                  act: b.quarantined ? 'release' : 'quarantine',
                                  batch: b,
                                  name: b.name,
                                });
                              }}
                            >
                              {b.quarantined ? 'Release' : 'Quarantine'}
                            </Button>
                            <Button
                              variant="ghost"
                              size="sm"
                              onClick={() => {
                                setOpen({ act: 'supplier-return', batch: b, name: b.name });
                              }}
                            >
                              Return
                            </Button>
                          </>
                        ) : null}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={CalendarX} title="No batches in the store" />
        )}
      </section>
      {open ? (
        <ActModal
          {...open}
          onClose={() => {
            setOpen(null);
          }}
        />
      ) : null}
    </>
  );
}
