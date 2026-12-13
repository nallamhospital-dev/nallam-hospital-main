import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ClipboardCheck, Plus } from 'lucide-react';
import { useState } from 'react';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { formatDateTime } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchCorrections, fetchShelf, problem, raiseCorrection, REASONS, STORE_KEY } from '../api';

function NewCorrection({
  places,
  onClose,
}: {
  places: ('CENTRAL_STORE' | 'PHARMACY')[];
  onClose: () => void;
}) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [place, setPlace] = useState(places[0] ?? 'CENTRAL_STORE');
  const [batchId, setBatchId] = useState('');
  const [counted, setCounted] = useState('');
  const [reason, setReason] = useState('');
  const [description, setDescription] = useState('');
  const shelf = useQuery({
    queryKey: [...STORE_KEY, 'shelf', place],
    queryFn: () => fetchShelf(place),
  });
  const batches = (shelf.data?.items ?? []).flatMap((i) =>
    i.batches.map((b) => ({ ...b, name: i.name })),
  );
  const chosen = batches.find((b) => String(b.batchId) === batchId);
  const save = useMutation({
    mutationFn: () =>
      raiseCorrection({
        place,
        batchId: Number(batchId),
        physicalQty: Number(counted),
        reason,
        description,
      }),
    onSuccess: (a) => {
      void queryClient.invalidateQueries({ queryKey: STORE_KEY });
      toast(
        a.status === 'APPROVED' ? `${a.adjNo} posted.` : `${a.adjNo} sent to the Admin / Owner.`,
        'success',
      );
      onClose();
    },
  });
  return (
    <Modal
      title="New stock correction"
      subtitle="Stock changes only when the Admin or Owner approves."
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            busy={save.isPending}
            disabled={!chosen || counted === ''}
            onClick={() => {
              save.mutate();
            }}
          >
            Send for approval
          </Button>
        </>
      }
    >
      {problem(save.error) ? <Alert tone="danger">{problem(save.error)}</Alert> : null}
      <div className="form-grid">
        {places.length > 1 ? (
          <div className="field col-12">
            <label htmlFor="corr-place">Shelf</label>
            <select
              id="corr-place"
              className="input"
              value={place}
              onChange={(e) => {
                setPlace(e.target.value as typeof place);
                setBatchId('');
              }}
            >
              {places.map((p) => (
                <option key={p} value={p}>
                  {p === 'CENTRAL_STORE' ? 'Central Store' : 'Pharmacy'}
                </option>
              ))}
            </select>
          </div>
        ) : null}
        <div className="field col-12">
          <label htmlFor="corr-batch">Item and batch</label>
          <select
            id="corr-batch"
            className="input"
            value={batchId}
            onChange={(e) => {
              setBatchId(e.target.value);
            }}
          >
            <option value="">Choose…</option>
            {batches.map((b) => (
              <option key={b.batchId} value={b.batchId}>
                {b.name} · {b.batchNo} · system {b.qty}
              </option>
            ))}
          </select>
        </div>
        <div className="field col-4">
          <label htmlFor="corr-counted">Counted qty</label>
          <input
            id="corr-counted"
            className="input"
            type="number"
            min={0}
            value={counted}
            onChange={(e) => {
              setCounted(e.target.value);
            }}
          />
          {chosen ? <div className="field-hint">System: {chosen.qty}</div> : null}
        </div>
        <div className="field col-8">
          <label htmlFor="corr-reason">Reason</label>
          <select
            id="corr-reason"
            className="input"
            value={reason}
            onChange={(e) => {
              setReason(e.target.value);
            }}
          >
            <option value="">Choose…</option>
            {REASONS.map(([v, l]) => (
              <option key={v} value={v}>
                {l}
              </option>
            ))}
          </select>
        </div>
        <div className="field col-12">
          <label htmlFor="corr-desc">What happened</label>
          <input
            id="corr-desc"
            className="input"
            maxLength={300}
            value={description}
            onChange={(e) => {
              setDescription(e.target.value);
            }}
          />
        </div>
      </div>
    </Modal>
  );
}

/** Stock Corrections (demo adjustments.js): raised by the store or pharmacy, decided in Approvals. */
export function CorrectionsPage() {
  const { data: me } = useCurrentUser();
  const [open, setOpen] = useState(false);
  const query = useQuery({ queryKey: [...STORE_KEY, 'corrections'], queryFn: fetchCorrections });
  const places = [
    ...(hasPermission(me, 'store.transfer') ? (['CENTRAL_STORE'] as const) : []),
    ...(hasPermission(me, 'pharmacy.bill') ? (['PHARMACY'] as const) : []),
  ];
  const canRaise = hasPermission(me, 'adjustment.request') && places.length > 0;
  return (
    <>
      <PageHeader
        subtitle="Counts that differ from the system. The Admin or Owner approves each one in Approvals before stock changes."
        actions={
          canRaise ? (
            <Button
              variant="primary"
              onClick={() => {
                setOpen(true);
              }}
            >
              <Plus aria-hidden="true" />
              New correction
            </Button>
          ) : null
        }
      />
      <section className="inv-workbench card">
        {!query.data ? (
          <Spinner dark />
        ) : query.data.length ? (
          <div className="table-scroll">
            <table className="table">
              <thead>
                <tr>
                  <th>No</th>
                  <th>Shelf</th>
                  <th>Item / batch</th>
                  <th className="ta-right">System</th>
                  <th className="ta-right">Counted</th>
                  <th>Reason</th>
                  <th>Status</th>
                  <th>Raised</th>
                </tr>
              </thead>
              <tbody>
                {query.data.map((a) => (
                  <tr key={a.id}>
                    <td className="mono strong">{a.adjNo}</td>
                    <td>{a.place}</td>
                    <td>
                      {a.itemName}
                      <div className="cell-sub">{a.batchNo}</div>
                    </td>
                    <td className="ta-right">{a.systemQty}</td>
                    <td className="ta-right">{a.physicalQty}</td>
                    <td className="small">
                      {REASONS.find(([v]) => v === a.reason)?.[1] ?? a.reason}
                      <div className="cell-sub">{a.description}</div>
                    </td>
                    <td>
                      <Badge
                        tone={
                          a.status === 'APPROVED'
                            ? 'success'
                            : a.status === 'REJECTED'
                              ? 'danger'
                              : 'warning'
                        }
                      >
                        {a.status === 'PENDING'
                          ? 'Waiting'
                          : a.status === 'APPROVED'
                            ? 'Approved'
                            : 'Rejected'}
                      </Badge>
                      {a.highValue ? <Badge tone="danger">High value</Badge> : null}
                    </td>
                    <td className="small">
                      {formatDateTime(a.requestedAt)}
                      <div className="cell-sub">{a.requestedBy}</div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={ClipboardCheck} title="No stock corrections yet" />
        )}
      </section>
      {open ? (
        <NewCorrection
          places={[...places]}
          onClose={() => {
            setOpen(false);
          }}
        />
      ) : null}
    </>
  );
}
