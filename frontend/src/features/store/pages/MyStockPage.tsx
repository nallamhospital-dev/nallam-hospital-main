import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Boxes } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { formatDate } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  fetchMyPlaces,
  fetchPlaceShelf,
  problem,
  returnPlaceStock,
  STORE_KEY,
  recordPlaceUse,
  type BatchRow,
} from '../api';

type Action = { kind: 'use' | 'return'; batch: BatchRow; name: string };

const USES: [string, string][] = [
  ['PATIENT', 'For a patient'],
  ['DEPARTMENT', 'Department use'],
  ['DAMAGED', 'Damaged / wasted'],
];

function ActionModal({
  place,
  action,
  onClose,
}: {
  place: string;
  action: Action;
  onClose: () => void;
}) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [qty, setQty] = useState('1');
  const [kind, setKind] = useState('PATIENT');
  const [note, setNote] = useState('');
  const save = useMutation({
    mutationFn: () =>
      action.kind === 'use'
        ? recordPlaceUse(place, { batchId: action.batch.batchId, qty: Number(qty), kind, note })
        : returnPlaceStock(place, { batchId: action.batch.batchId, qty: Number(qty), note }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: STORE_KEY });
      toast(action.kind === 'use' ? 'Use recorded.' : 'Sent back to the store.', 'success');
      onClose();
    },
  });
  return (
    <Modal
      title={`${action.kind === 'use' ? 'Record use' : 'Return to store'} · ${action.name}`}
      subtitle={`Batch ${action.batch.batchNo} · ${String(action.batch.qty)} here`}
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            busy={save.isPending}
            onClick={() => {
              save.mutate();
            }}
          >
            Save
          </Button>
        </>
      }
    >
      {problem(save.error) ? <Alert tone="danger">{problem(save.error)}</Alert> : null}
      <div className="form-grid">
        <div className="field col-4">
          <label htmlFor="ms-qty">Quantity</label>
          <input
            id="ms-qty"
            className="input"
            type="number"
            min={1}
            max={action.batch.qty}
            value={qty}
            onChange={(e) => {
              setQty(e.target.value);
            }}
          />
        </div>
        {action.kind === 'use' ? (
          <div className="field col-8">
            <label htmlFor="ms-kind">Used for</label>
            <select
              id="ms-kind"
              className="input"
              value={kind}
              onChange={(e) => {
                setKind(e.target.value);
              }}
            >
              {USES.map(([v, l]) => (
                <option key={v} value={v}>
                  {l}
                </option>
              ))}
            </select>
          </div>
        ) : null}
        <div className="field col-12">
          <label htmlFor="ms-note">
            {action.kind === 'use' ? 'Patient / bed, or what was damaged' : 'Why it goes back'}
          </label>
          <input
            id="ms-note"
            className="input"
            maxLength={200}
            value={note}
            onChange={(e) => {
              setNote(e.target.value);
            }}
          />
        </div>
      </div>
    </Modal>
  );
}

/** Department Stock (demo "My Stock", my-stock.js): a place's own shelf, its use and returns. */
export function MyStockPage() {
  const { data: me } = useCurrentUser();
  const places = useQuery({ queryKey: [...STORE_KEY, 'my-places'], queryFn: fetchMyPlaces });
  const own = (places.data ?? []).filter((p) => p.code !== 'PHARMACY');
  const [pick, setPick] = useState('');
  const place = pick || own[0]?.code || '';
  const shelf = useQuery({
    queryKey: [...STORE_KEY, 'place-shelf', place],
    queryFn: () => fetchPlaceShelf(place),
    enabled: place !== '',
  });
  const [action, setAction] = useState<Action | null>(null);
  const items = (shelf.data?.items ?? []).filter((i) => i.batches.length > 0);
  return (
    <>
      <PageHeader subtitle="Your place's own shelf: record what was used and send back what is not needed." />
      {places.data && !own.length ? (
        <section className="card">
          <EmptyState
            icon={Boxes}
            title="You are not in a ward or department yet"
            action={
              hasPermission(me, 'inventory.view') ? (
                <div className="row">
                  <Link className="btn btn-primary" to="/store/stock">
                    Open Store Stock
                  </Link>
                  <Link className="btn btn-secondary" to="/pharmacy/stock">
                    Open Pharmacy Stock
                  </Link>
                </div>
              ) : null
            }
          >
            This page shows the medicines and supplies kept in your own ward or department.{' '}
            {hasPermission(me, 'settings.manage') ? (
              <>
                To add staff to one, open <Link to="/settings/stock-places">Stock places</Link>.
              </>
            ) : (
              'Ask the Super Admin to add you to yours.'
            )}
          </EmptyState>
        </section>
      ) : null}
      {own.length > 1 ? (
        <div className="toolbar inv-toolbar">
          <select
            className="input"
            aria-label="Place"
            value={place}
            onChange={(e) => {
              setPick(e.target.value);
            }}
          >
            {own.map((p) => (
              <option key={p.code} value={p.code}>
                {p.name}
              </option>
            ))}
          </select>
        </div>
      ) : null}
      {place ? (
        <section className="inv-workbench card">
          {!shelf.data ? (
            <Spinner dark />
          ) : items.length ? (
            <div className="table-scroll">
              <table className="table dense">
                <thead>
                  <tr>
                    <th>Item</th>
                    <th>Batch</th>
                    <th>Expiry</th>
                    <th className="ta-right">Here</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {items.flatMap((i) =>
                    i.batches.map((b) => (
                      <tr key={b.batchId}>
                        <td>
                          {i.name}
                          <div className="cell-sub">{i.unit}</div>
                        </td>
                        <td className="mono">{b.batchNo}</td>
                        <td>{b.expiryDate ? formatDate(b.expiryDate) : '—'}</td>
                        <td className="ta-right strong">{b.qty}</td>
                        <td className="ta-right">
                          <Button
                            variant="secondary"
                            size="sm"
                            onClick={() => {
                              setAction({ kind: 'use', batch: b, name: i.name });
                            }}
                          >
                            Record use
                          </Button>
                          <Button
                            variant="ghost"
                            size="sm"
                            onClick={() => {
                              setAction({ kind: 'return', batch: b, name: i.name });
                            }}
                          >
                            Return
                          </Button>
                        </td>
                      </tr>
                    )),
                  )}
                </tbody>
              </table>
            </div>
          ) : (
            <EmptyState icon={Boxes} title="Nothing on this shelf yet" />
          )}
        </section>
      ) : null}
      {action ? (
        <ActionModal
          place={place}
          action={action}
          onClose={() => {
            setAction(null);
          }}
        />
      ) : null}
    </>
  );
}
