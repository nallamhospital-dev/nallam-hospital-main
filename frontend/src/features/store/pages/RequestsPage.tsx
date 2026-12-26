import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ClipboardList, Plus, Search, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { useToast } from '@/shared/hooks/useToast';
import { formatDateTime } from '@/shared/lib/format';
import { wholeProblem } from '@/shared/lib/wholeNumber';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { QuantityInput } from '@/shared/ui/QuantityInput';
import { Spinner } from '@/shared/ui/Spinner';
import {
  askStore,
  cancelRequest,
  fetchInbox,
  fetchMyPlaces,
  fetchMyRequests,
  issueRequest,
  problem,
  receiveRequest,
  refuseRequest,
  REQUEST_LABEL,
  REQUEST_TONE,
  resolveShort,
  searchItems,
  STORE_KEY,
  type Option,
  type StockRequest,
} from '../api';

const MAX_ASK = 5000;
const KEY = [...STORE_KEY, 'requests'] as const;

function AskModal({
  places,
  onClose,
}: {
  places: { code: string; name: string }[];
  onClose: () => void;
}) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [place, setPlace] = useState(places[0]?.code ?? '');
  const [rows, setRows] = useState<{ item: Option; qty: string }[]>([]);
  const [note, setNote] = useState('');
  const [q, setQ] = useState('');
  const needle = useDebouncedValue(q.trim(), 200);
  const items = useQuery({
    queryKey: [...STORE_KEY, 'items', needle],
    queryFn: ({ signal }) => searchItems(needle, signal),
    enabled: needle.length >= 2,
  });
  const save = useMutation({
    mutationFn: () =>
      askStore(
        place,
        rows.map((r) => ({ itemId: r.item.id, qty: Number(r.qty) })),
        note,
      ),
    onSuccess: (r) => {
      void queryClient.invalidateQueries({ queryKey: KEY });
      toast(`${r.requestNo} sent to the store.`, 'success');
      onClose();
    },
  });
  return (
    <Modal
      title="Ask the store"
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            disabled={
              rows.length === 0 || rows.some((r) => wholeProblem(r.qty, 1, MAX_ASK) !== null)
            }
            busy={save.isPending}
            onClick={() => {
              save.mutate();
            }}
          >
            Send request
          </Button>
        </>
      }
    >
      {problem(save.error) ? <Alert tone="danger">{problem(save.error)}</Alert> : null}
      {places.length > 1 ? (
        <div className="field mb-1">
          <label htmlFor="ask-place">For</label>
          <select
            id="ask-place"
            className="input"
            value={place}
            onChange={(e) => {
              setPlace(e.target.value);
            }}
          >
            {places.map((p) => (
              <option key={p.code} value={p.code}>
                {p.name}
              </option>
            ))}
          </select>
        </div>
      ) : null}
      <div className="search">
        <Search aria-hidden="true" />
        <input
          className="input"
          type="search"
          aria-label="Find item"
          placeholder="Add item…"
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
          }}
        />
      </div>
      {needle.length >= 2 && items.data ? (
        <ul className="pick-list mt-1">
          {items.data
            .filter((o) => !rows.some((r) => r.item.id === o.id))
            .slice(0, 6)
            .map((o) => (
              <li key={o.id}>
                <button
                  type="button"
                  className="btn btn-ghost btn-block"
                  onClick={() => {
                    setRows((xs) => [...xs, { item: o, qty: '1' }]);
                    setQ('');
                  }}
                >
                  <strong>{o.name}</strong>
                  <span className="muted small"> · {o.unit}</span>
                </button>
              </li>
            ))}
        </ul>
      ) : null}
      <table className="table dense mt-1">
        <tbody>
          {rows.map((r, k) => (
            <tr key={r.item.id}>
              <td>{r.item.name}</td>
              <td className="col-qty">
                <QuantityInput
                  label={`Quantity of ${r.item.name}`}
                  max={MAX_ASK}
                  value={r.qty}
                  onChange={(qty) => {
                    setRows((xs) => xs.map((x, j) => (j === k ? { ...x, qty } : x)));
                  }}
                />
              </td>
              <td className="ta-right">
                <Button
                  variant="ghost"
                  size="sm"
                  aria-label={`Remove ${r.item.name}`}
                  onClick={() => {
                    setRows((xs) => xs.filter((_, j) => j !== k));
                  }}
                >
                  <Trash2 aria-hidden="true" />
                </Button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="field mt-1">
        <label htmlFor="ask-note">Note</label>
        <input
          id="ask-note"
          className="input"
          maxLength={200}
          value={note}
          onChange={(e) => {
            setNote(e.target.value);
          }}
        />
      </div>
    </Modal>
  );
}

/** The store gives, gives less with a note, or refuses with a reason. */
function IssueModal({ request: r, onClose }: { request: StockRequest; onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [give, setGive] = useState<Record<number, string>>(() =>
    Object.fromEntries(r.lines.map((l) => [l.itemId, String(l.askedQty)])),
  );
  const [note, setNote] = useState('');
  const [receiver, setReceiver] = useState('');
  const done = (x: StockRequest) => {
    void queryClient.invalidateQueries({ queryKey: STORE_KEY });
    toast(`${x.requestNo}: ${REQUEST_LABEL[x.status]}.`, 'success');
    onClose();
  };
  const issue = useMutation({
    mutationFn: () =>
      issueRequest(
        r.id,
        r.lines.map((l) => ({ itemId: l.itemId, qty: Number(give[l.itemId]) })),
        note,
        receiver,
      ),
    onSuccess: done,
  });
  const refuse = useMutation({ mutationFn: () => refuseRequest(r.id, note), onSuccess: done });
  const error = problem(issue.error) ?? problem(refuse.error);
  return (
    <Modal
      title={`${r.requestNo} · ${r.place}`}
      subtitle={`Asked by ${r.requestedBy} · ${formatDateTime(r.requestedAt)}${r.note ? ` · “${r.note}”` : ''}`}
      onClose={onClose}
      footer={
        <>
          <Button
            variant="danger"
            busy={refuse.isPending}
            onClick={() => {
              refuse.mutate();
            }}
          >
            Cannot give
          </Button>
          <Button
            variant="primary"
            busy={issue.isPending}
            disabled={r.lines.some(
              (l) => wholeProblem(give[l.itemId] ?? '', 0, l.askedQty) !== null,
            )}
            onClick={() => {
              issue.mutate();
            }}
          >
            Give stock
          </Button>
        </>
      }
    >
      {error ? <Alert tone="danger">{error}</Alert> : null}
      <table className="table dense">
        <thead>
          <tr>
            <th>Item</th>
            <th className="ta-right">Asked</th>
            <th>Give</th>
          </tr>
        </thead>
        <tbody>
          {r.lines.map((l) => (
            <tr key={l.itemId}>
              <td>
                {l.itemName}
                <div className="cell-sub">{l.unit}</div>
              </td>
              <td className="ta-right">{l.askedQty}</td>
              <td className="col-qty">
                <QuantityInput
                  label={`Give ${l.itemName}`}
                  min={0}
                  max={l.askedQty}
                  value={give[l.itemId] ?? ''}
                  onChange={(v) => {
                    setGive((x) => ({ ...x, [l.itemId]: v }));
                  }}
                />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {r.placeCode === 'HOUSEKEEPING' ? (
        <div className="field mt-1">
          <label htmlFor="issue-receiver">
            Handed to (name) <span className="req">*</span>
          </label>
          <input
            id="issue-receiver"
            className="input"
            maxLength={100}
            value={receiver}
            onChange={(e) => {
              setReceiver(e.target.value);
            }}
          />
        </div>
      ) : null}
      <div className="field mt-1">
        <label htmlFor="issue-note">Note (required when giving less or refusing)</label>
        <input
          id="issue-note"
          className="input"
          maxLength={200}
          value={note}
          onChange={(e) => {
            setNote(e.target.value);
          }}
        />
      </div>
    </Modal>
  );
}

function ReceiveModal({ request: r, onClose }: { request: StockRequest; onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [got, setGot] = useState<Record<number, string>>(() =>
    Object.fromEntries(r.issued.map((i) => [i.batchId, String(i.issuedQty)])),
  );
  const save = useMutation({
    mutationFn: () =>
      receiveRequest(
        r.id,
        r.issued.map((i) => ({ batchId: i.batchId, qty: Number(got[i.batchId]) })),
      ),
    onSuccess: (x) => {
      void queryClient.invalidateQueries({ queryKey: STORE_KEY });
      toast(
        `${x.requestNo}: ${REQUEST_LABEL[x.status]}.`,
        x.status === 'SHORT' ? 'warning' : 'success',
      );
      onClose();
    },
  });
  return (
    <Modal
      title={`Confirm what arrived · ${r.requestNo}`}
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            busy={save.isPending}
            disabled={r.issued.some(
              (i) => wholeProblem(got[i.batchId] ?? '', 0, i.issuedQty) !== null,
            )}
            onClick={() => {
              save.mutate();
            }}
          >
            Confirm
          </Button>
        </>
      }
    >
      {problem(save.error) ? <Alert tone="danger">{problem(save.error)}</Alert> : null}
      <table className="table dense">
        <thead>
          <tr>
            <th>Item / batch</th>
            <th className="ta-right">Sent</th>
            <th>Arrived</th>
          </tr>
        </thead>
        <tbody>
          {r.issued.map((i) => (
            <tr key={i.batchId}>
              <td>
                {i.itemName}
                <div className="cell-sub">{i.batchNo}</div>
              </td>
              <td className="ta-right">{i.issuedQty}</td>
              <td className="col-qty">
                <QuantityInput
                  label={`Arrived ${i.itemName} ${i.batchNo}`}
                  min={0}
                  max={i.issuedQty}
                  value={got[i.batchId] ?? ''}
                  onChange={(v) => {
                    setGot((x) => ({ ...x, [i.batchId]: v }));
                  }}
                />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </Modal>
  );
}

function ResolveModal({ request: r, onClose }: { request: StockRequest; onClose: () => void }) {
  const queryClient = useQueryClient();
  const [note, setNote] = useState('');
  const save = useMutation({
    mutationFn: (found: boolean) => resolveShort(r.id, found, note),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: STORE_KEY });
      onClose();
    },
  });
  return (
    <Modal
      title={`Short arrival · ${r.requestNo}`}
      subtitle="Found it: back to the store shelf. Not found: written off as lost."
      onClose={onClose}
      footer={
        <>
          <Button
            variant="danger"
            busy={save.isPending}
            onClick={() => {
              save.mutate(false);
            }}
          >
            Write off
          </Button>
          <Button
            variant="primary"
            busy={save.isPending}
            onClick={() => {
              save.mutate(true);
            }}
          >
            Found — back to store
          </Button>
        </>
      }
    >
      {problem(save.error) ? <Alert tone="danger">{problem(save.error)}</Alert> : null}
      <div className="field">
        <label htmlFor="resolve-note">
          What happened <span className="req">*</span>
        </label>
        <input
          id="resolve-note"
          className="input"
          maxLength={200}
          value={note}
          onChange={(e) => {
            setNote(e.target.value);
          }}
        />
      </div>
    </Modal>
  );
}

type Open =
  { kind: 'ask' } | { kind: 'issue' | 'receive' | 'resolve'; request: StockRequest } | null;

/** Stock Requests (demo requests.js): places ask, the store gives, the place confirms. */
export function RequestsPage() {
  const { data: me } = useCurrentUser();
  const queryClient = useQueryClient();
  const isStore = hasPermission(me, 'stock.issue');
  const [picked, setTab] = useState<'inbox' | 'mine' | null>(null);
  const tab = picked ?? (isStore ? 'inbox' : 'mine');
  const [open, setOpen] = useState<Open>(null);
  const places = useQuery({
    queryKey: [...STORE_KEY, 'my-places'],
    queryFn: fetchMyPlaces,
    enabled: hasPermission(me, 'stock.request'),
  });
  const list = useQuery({
    queryKey: [...KEY, tab],
    queryFn: tab === 'inbox' ? fetchInbox : fetchMyRequests,
  });
  const [cancelling, setCancelling] = useState<StockRequest | null>(null);
  const cancel = useMutation({
    mutationFn: cancelRequest,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: KEY });
    },
  });
  const myPlaces = places.data ?? [];
  return (
    <>
      <PageHeader
        subtitle="Places ask the store for stock; it travels On the way until the place confirms what arrived."
        actions={
          myPlaces.length ? (
            <Button
              variant="primary"
              onClick={() => {
                setOpen({ kind: 'ask' });
              }}
            >
              <Plus aria-hidden="true" />
              Ask the store
            </Button>
          ) : null
        }
      />
      {places.data && !myPlaces.length && !isStore ? (
        <Alert tone="info">
          You are not staff of any place yet. The Super Admin adds you in Settings → Stock places.
        </Alert>
      ) : null}
      <section className="inv-workbench card">
        <div className="inv-seg-header">
          <div className="inv-seg-tabs" role="tablist" aria-label="Requests">
            {isStore ? (
              <button
                type="button"
                role="tab"
                aria-selected={tab === 'inbox'}
                className={tab === 'inbox' ? 'inv-seg-tab active' : 'inv-seg-tab'}
                onClick={() => {
                  setTab('inbox');
                }}
              >
                Store inbox
              </button>
            ) : null}
            {myPlaces.length ? (
              <button
                type="button"
                role="tab"
                aria-selected={tab === 'mine'}
                className={tab === 'mine' ? 'inv-seg-tab active' : 'inv-seg-tab'}
                onClick={() => {
                  setTab('mine');
                }}
              >
                My place&apos;s requests
              </button>
            ) : null}
          </div>
        </div>
        {!list.data ? (
          <Spinner dark />
        ) : list.data.length ? (
          <div className="table-scroll">
            <table className="table">
              <thead>
                <tr>
                  <th>Request</th>
                  <th>Place</th>
                  <th>Items</th>
                  <th>Status</th>
                  <th>Asked</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {list.data.map((r) => (
                  <tr key={r.id}>
                    <td className="mono strong">{r.requestNo}</td>
                    <td>{r.place}</td>
                    <td className="small">
                      {r.lines.map((l) => `${l.itemName} × ${String(l.askedQty)}`).join('; ')}
                      {r.answer ? <div className="cell-sub">Store: {r.answer}</div> : null}
                    </td>
                    <td>
                      <Badge tone={REQUEST_TONE[r.status]}>{REQUEST_LABEL[r.status]}</Badge>
                    </td>
                    <td className="small">
                      {formatDateTime(r.requestedAt)}
                      <div className="cell-sub">{r.requestedBy}</div>
                    </td>
                    <td className="ta-right">
                      {tab === 'inbox' && r.status === 'REQUESTED' ? (
                        <Button
                          variant="primary"
                          size="sm"
                          onClick={() => {
                            setOpen({ kind: 'issue', request: r });
                          }}
                        >
                          Give
                        </Button>
                      ) : null}
                      {tab === 'inbox' && r.status === 'SHORT' ? (
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={() => {
                            setOpen({ kind: 'resolve', request: r });
                          }}
                        >
                          Resolve
                        </Button>
                      ) : null}
                      {tab === 'mine' && r.status === 'ISSUED' ? (
                        <Button
                          variant="primary"
                          size="sm"
                          onClick={() => {
                            setOpen({ kind: 'receive', request: r });
                          }}
                        >
                          Confirm arrival
                        </Button>
                      ) : null}
                      {tab === 'mine' && r.status === 'REQUESTED' && r.mine ? (
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => {
                            cancel.reset();
                            setCancelling(r);
                          }}
                        >
                          Cancel
                        </Button>
                      ) : null}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={ClipboardList} title="No requests" />
        )}
      </section>
      {open?.kind === 'ask' ? (
        <AskModal
          places={myPlaces}
          onClose={() => {
            setOpen(null);
          }}
        />
      ) : null}
      {open?.kind === 'issue' ? (
        <IssueModal
          request={open.request}
          onClose={() => {
            setOpen(null);
          }}
        />
      ) : null}
      {open?.kind === 'receive' ? (
        <ReceiveModal
          request={open.request}
          onClose={() => {
            setOpen(null);
          }}
        />
      ) : null}
      {open?.kind === 'resolve' ? (
        <ResolveModal
          request={open.request}
          onClose={() => {
            setOpen(null);
          }}
        />
      ) : null}
      {cancelling ? (
        <ConfirmDialog
          title="Cancel this request?"
          message={`${cancelling.requestNo} is taken back, and the store will not give it. To ask again, make a new request.`}
          confirmLabel="Cancel request"
          cancelLabel="Keep it"
          tone="danger"
          busy={cancel.isPending}
          error={problem(cancel.error) ?? undefined}
          onConfirm={() => {
            cancel.mutate(cancelling.id, {
              onSuccess: () => {
                setCancelling(null);
              },
            });
          }}
          onCancel={() => {
            setCancelling(null);
          }}
        />
      ) : null}
    </>
  );
}
