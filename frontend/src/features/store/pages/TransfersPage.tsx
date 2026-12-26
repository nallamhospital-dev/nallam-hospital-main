import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowRightLeft, Boxes, Search, Truck } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { formatDate, formatDateTime } from '@/shared/lib/format';
import { wholeProblem } from '@/shared/lib/wholeNumber';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { QuantityInput } from '@/shared/ui/QuantityInput';
import { Spinner } from '@/shared/ui/Spinner';
import {
  fetchShelf,
  fetchSuggestions,
  fetchTransfers,
  problem,
  sendToPharmacy,
  STORE_KEY,
  ymd,
} from '../api';
import { WaitingBills } from '../components/WaitingBills';

type Tab = 'bulk' | 'history';

const SHOWN_LOW = 5;

/**
 * Store → Pharmacy (demo transfers.js): refill suggestions and a batch sheet; the store's stock
 * goes down and the pharmacy's up at once, all lines or none.
 */
export function TransfersPage() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [tab, setTab] = useState<Tab>('bulk');
  const [qty, setQty] = useState<Record<number, string>>({});
  const [note, setNote] = useState('');
  const [q, setQ] = useState('');
  const today = ymd(new Date());
  const shelf = useQuery({
    queryKey: [...STORE_KEY, 'shelf', 'CENTRAL_STORE'],
    queryFn: () => fetchShelf('CENTRAL_STORE'),
  });
  const suggestions = useQuery({
    queryKey: [...STORE_KEY, 'suggestions'],
    queryFn: fetchSuggestions,
  });
  const history = useQuery({
    queryKey: [...STORE_KEY, 'transfers'],
    queryFn: () => fetchTransfers(ymd(new Date(Date.now() - 29 * 86_400_000)), today),
    enabled: tab === 'history',
  });
  const inStore = new Map(
    (shelf.data?.items ?? []).flatMap((i) => i.batches.map((b) => [b.batchId, b.qty] as const)),
  );
  const typed = Object.entries(qty).filter(([, v]) => v !== '');
  const wrongQty = typed.some(
    ([batchId, v]) => wholeProblem(v, 1, inStore.get(Number(batchId)) ?? 0) !== null,
  );
  const lines = typed.map(([batchId, v]) => ({ batchId: Number(batchId), qty: Number(v) }));
  const send = useMutation({
    mutationFn: () => sendToPharmacy(lines, note),
    onSuccess: (t) => {
      setQty({});
      setNote('');
      void queryClient.invalidateQueries({ queryKey: STORE_KEY });
      toast(`${t.transferNo} sent to the pharmacy.`, 'success');
    },
  });
  const wanted = new Set(suggestions.data?.map((s) => s.itemId));
  const needle = q.trim().toLowerCase();
  const items = (shelf.data?.items ?? [])
    .filter((i) => i.batches.length > 0 && (!needle || i.name.toLowerCase().includes(needle)))
    .sort((a, b) => Number(wanted.has(b.itemId)) - Number(wanted.has(a.itemId)));
  return (
    <>
      <PageHeader subtitle="Send stock from the Central Store to the pharmacy shelf. Both shelves change at once." />
      <WaitingBills count={shelf.data?.waitingBills} />
      <section className="inv-workbench card">
        <div className="inv-seg-header">
          <div className="inv-seg-tabs" role="tablist" aria-label="Store to pharmacy">
            {(
              [
                ['bulk', 'Bulk transfer'],
                ['history', 'Transfer history'],
              ] as const
            ).map(([id, label]) => (
              <button
                key={id}
                type="button"
                role="tab"
                aria-selected={tab === id}
                className={tab === id ? 'inv-seg-tab active' : 'inv-seg-tab'}
                onClick={() => {
                  setTab(id);
                }}
              >
                {label}
              </button>
            ))}
          </div>
        </div>
        {tab === 'bulk' ? (
          <div className="card-body">
            {suggestions.data?.length ? (
              <Alert tone="info">
                <strong>
                  The pharmacy is low on {suggestions.data.length}{' '}
                  {suggestions.data.length === 1 ? 'item' : 'items'}.
                </strong>{' '}
                {suggestions.data
                  .slice(0, SHOWN_LOW)
                  .map((s) => `${s.name} (${String(s.pharmacyQty)} left)`)
                  .join(', ')}
                {suggestions.data.length > SHOWN_LOW
                  ? ` and ${String(suggestions.data.length - SHOWN_LOW)} more`
                  : ''}
                . They are first in the list below.
              </Alert>
            ) : null}
            {problem(send.error) ? <Alert tone="danger">{problem(send.error)}</Alert> : null}
            <div className="toolbar inv-toolbar">
              <div className="search">
                <Search aria-hidden="true" />
                <input
                  className="input"
                  type="search"
                  aria-label="Search store stock"
                  placeholder="Search item…"
                  value={q}
                  onChange={(e) => {
                    setQ(e.target.value);
                  }}
                />
              </div>
            </div>
            {shelf.isError ? (
              <Alert tone="danger">The stock could not be loaded. Please refresh the page.</Alert>
            ) : !shelf.data ? (
              <Spinner dark />
            ) : !items.length ? (
              <EmptyState
                icon={Boxes}
                title={
                  needle ? 'No store stock matches this search' : 'Nothing in the store to send'
                }
              />
            ) : (
              <div className="table-scroll">
                <table className="table dense">
                  <thead>
                    <tr>
                      <th>Item</th>
                      <th>Batch</th>
                      <th>Expiry</th>
                      <th className="ta-right">In store</th>
                      <th>Send</th>
                    </tr>
                  </thead>
                  <tbody>
                    {items.flatMap((i) =>
                      i.batches.map((b, k) => {
                        const blocked =
                          b.expiryDate != null && b.expiryDate <= today
                            ? 'Expired'
                            : b.quarantined
                              ? 'Quarantined'
                              : !i.active
                                ? 'Stopped'
                                : null;
                        return (
                          <tr key={b.batchId}>
                            <td>
                              {k === 0 ? (
                                <>
                                  <div className="cell-main">{i.name}</div>
                                  {wanted.has(i.itemId) ? (
                                    <div className="cell-sub text-danger">Pharmacy low</div>
                                  ) : null}
                                </>
                              ) : null}
                            </td>
                            <td className="mono">{b.batchNo}</td>
                            <td>{b.expiryDate ? formatDate(b.expiryDate) : '—'}</td>
                            <td className="ta-right">{b.qty}</td>
                            <td>
                              {blocked ? (
                                <>
                                  <Badge tone={blocked === 'Expired' ? 'danger' : 'warning'}>
                                    {blocked}
                                  </Badge>
                                  <div className="cell-sub">Cannot be sent</div>
                                </>
                              ) : (
                                <QuantityInput
                                  label={`Send ${i.name} batch ${b.batchNo}`}
                                  max={b.qty}
                                  tooMany={`Only ${String(b.qty)} in the store`}
                                  optional
                                  value={qty[b.batchId] ?? ''}
                                  onChange={(v) => {
                                    setQty((x) => ({ ...x, [b.batchId]: v }));
                                  }}
                                />
                              )}
                            </td>
                          </tr>
                        );
                      }),
                    )}
                  </tbody>
                </table>
              </div>
            )}
            <div className="row-between mt-2">
              <input
                className="input"
                aria-label="Note"
                maxLength={200}
                placeholder="Note (optional)"
                value={note}
                onChange={(e) => {
                  setNote(e.target.value);
                }}
              />
              <Button
                variant="primary"
                disabled={lines.length === 0 || wrongQty}
                busy={send.isPending}
                onClick={() => {
                  send.mutate();
                }}
              >
                <Truck aria-hidden="true" />
                Send {lines.length} line(s) to pharmacy
              </Button>
            </div>
          </div>
        ) : !history.data ? (
          <Spinner dark />
        ) : history.data.length ? (
          <div className="table-scroll">
            <table className="table">
              <thead>
                <tr>
                  <th>Transfer</th>
                  <th>When</th>
                  <th>Lines</th>
                  <th>By</th>
                </tr>
              </thead>
              <tbody>
                {history.data.map((t) => (
                  <tr key={t.id}>
                    <td className="mono strong">{t.transferNo}</td>
                    <td className="small">{formatDateTime(t.at)}</td>
                    <td className="small">
                      {t.lines
                        .map((l) => `${l.itemName} · ${l.batchNo} × ${String(l.qty)}`)
                        .join('; ')}
                    </td>
                    <td className="small">{t.by}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={ArrowRightLeft} title="No transfers in the last 30 days" />
        )}
      </section>
    </>
  );
}
