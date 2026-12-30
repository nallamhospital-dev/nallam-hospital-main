import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ClipboardCheck, Download, PackageOpen, Plus, Send, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { formatDate, formatDateTime } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  AskDialog,
  CountDialog,
  ItemDialog,
  ReceiveDialog,
  UseDialog,
} from '../components/LabStockDialogs';
import { downloadCsv } from '../csv';
import {
  askStore,
  cancelRequest,
  coming,
  type CountView,
  dayAgo,
  discardLot,
  fetchCounts,
  fetchItems,
  fetchLabRequests,
  fetchShelf,
  fetchUsed,
  fetchUses,
  KIND_TEXT,
  LAB_STOCK_KEY,
  type LabItem,
  type LabRequest,
  type Lot,
  openPack,
  qtyText,
  receiveRequest,
  recordUse,
  REQUEST_TEXT,
  reviewCount,
  saveItem,
  setItemActive,
  type Shelf,
  STORAGE_TEXT,
  submitCount,
  suggestedPacks,
  USE_TEXT,
} from '../stock';

type Tab = 'shelf' | 'requests' | 'counts' | 'log' | 'items' | 'used';

/** Lab Stock (demo lab/stock.js, slice L3a): shelf, requests, counts, use and used vs billed. */
export function LabStockPage() {
  const me = useCurrentUser().data;
  const [tab, setTab] = useState<Tab>('shelf');
  const canWork = hasPermission(me, 'lab.work');
  const tabs: [Tab, string, boolean][] = [
    ['shelf', 'Shelf', true],
    ['requests', 'Requests & receiving', canWork],
    ['counts', 'Counts', true],
    ['log', 'Usage log', true],
    ['items', 'Items', hasPermission(me, 'labtest.manage')],
    ['used', 'Used vs billed', hasPermission(me, 'management.view')],
  ];
  return (
    <>
      <PageHeader subtitle="Reagents, cards, strips, QC and tubes. Everything comes from the Central Store; tests are taken off by themselves." />
      <div className="h-box">
        <nav className="h-tabs" aria-label="Lab stock">
          {tabs
            .filter(([, , show]) => show)
            .map(([id, label]) => (
              <button
                type="button"
                key={id}
                className={`h-tab ${id === tab ? 'on' : ''}`}
                onClick={() => {
                  setTab(id);
                }}
              >
                {label}
              </button>
            ))}
        </nav>
        {tab === 'shelf' ? <ShelfTab canWork={canWork} /> : null}
        {tab === 'requests' ? <RequestsTab /> : null}
        {tab === 'counts' ? (
          <CountsTab canWork={canWork} canReview={hasPermission(me, 'management.view')} />
        ) : null}
        {tab === 'log' ? <LogTab /> : null}
        {tab === 'items' ? <ItemsTab /> : null}
        {tab === 'used' ? <UsedTab /> : null}
      </div>
    </>
  );
}

const useShelf = () =>
  useQuery({
    queryKey: [...LAB_STOCK_KEY, 'shelf'],
    queryFn: ({ signal }) => fetchShelf(signal),
  });
const useRequests = (enabled: boolean) =>
  useQuery({
    queryKey: [...LAB_STOCK_KEY, 'requests'],
    queryFn: ({ signal }) => fetchLabRequests(signal),
    enabled,
  });

/** Saves, then refreshes everything on this screen; a failure says why. */
function useAct<V, R>(fn: (v: V) => Promise<R>, done: string, after?: () => void) {
  const toast = useToast();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      toast(done, 'success');
      after?.();
      void queryClient.invalidateQueries({ queryKey: LAB_STOCK_KEY });
    },
    onError: (e) => {
      toast(errorText(e, 'Could not save. Try again.'), 'error');
    },
  });
}

const Failed = () => <Alert tone="danger">This list could not be loaded. Try again.</Alert>;

function ShelfTab({ canWork }: { canWork: boolean }) {
  const shelf = useShelf();
  const requests = useRequests(canWork);
  const [asking, setAsking] = useState<{ shelf: Shelf; packs: number }[] | null>(null);
  const [using, setUsing] = useState<Shelf | null>(null);
  const [opening, setOpening] = useState<Shelf | null>(null);
  const [discarding, setDiscarding] = useState<{ s: Shelf; lot: Lot } | null>(null);
  const ask = useAct(
    (v: { lines: { itemId: number; qty: number }[]; note: string }) => askStore(v.lines, v.note),
    'Request sent to the store.',
    () => {
      setAsking(null);
    },
  );
  const use = useAct(recordUse, 'Use recorded.', () => {
    setUsing(null);
  });
  const open = useAct(openPack, 'Pack opened.', () => {
    setOpening(null);
  });
  const discard = useAct(
    (d: { s: Shelf; lot: Lot }) => discardLot(d.s.item.id, d.lot.batchId),
    'Expired lot taken off.',
    () => {
      setDiscarding(null);
    },
  );
  if (shelf.isError) return <Failed />;
  if (!shelf.data) return <Spinner dark />;
  const way = coming(requests.data ?? []);
  const low = shelf.data
    .map((s) => ({ shelf: s, packs: suggestedPacks(s, way.get(s.item.id) ?? 0) }))
    .filter((x) => x.packs > 0);
  return (
    <>
      {canWork && requests.data && low.length ? (
        <div className="h-msg amber">
          {low.length} item{low.length > 1 ? 's are' : ' is'} running low.
          <span className="h-grow" />
          <Button
            size="sm"
            variant="primary"
            onClick={() => {
              setAsking(low);
            }}
          >
            <Send size={14} aria-hidden />
            Ask the store
          </Button>
        </div>
      ) : null}
      <div className="h-tablewrap">
        <table className="h-table">
          <thead>
            <tr>
              <th>Item</th>
              <th>In lab</th>
              <th>Lots</th>
              <th>Open pack</th>
              <th>Last counted</th>
              <th aria-label="Action" />
            </tr>
          </thead>
          <tbody>
            {shelf.data.map((s) => (
              <tr key={s.item.id}>
                <td>
                  <b>{s.item.name}</b>
                  <div className="h-line">
                    {KIND_TEXT[s.item.kind]} · {STORAGE_TEXT[s.item.storage]}
                    {s.item.active ? '' : ' · Stopped'}
                  </div>
                </td>
                <td>
                  <span className={s.qty <= s.item.askLevel ? 'h-late' : ''}>
                    {qtyText(s.qty)} {s.item.unit}
                  </span>
                  <div className="h-line">
                    {s.unrecorded > 0
                      ? `${qtyText(s.unrecorded)} used without stock on record`
                      : `ask at ${s.item.askLevel}, keep ${s.item.keepLevel}`}
                  </div>
                  {way.get(s.item.id) ? (
                    <div className="h-line">{way.get(s.item.id)} asked or on the way</div>
                  ) : null}
                </td>
                <td>
                  {s.lots.map((l) => (
                    <div className="h-line" key={l.batchId}>
                      <span className="mono">{l.batchNo}</span> · {qtyText(l.qty)}
                      {l.expiryDate ? ` · exp ${formatDate(l.expiryDate)}` : ''}
                      {l.expired ? <span className="h-late"> Expired</span> : null}
                      {l.expiring ? <span className="h-warn"> Expires soon</span> : null}
                      {l.quarantined ? <span className="h-warn"> On hold</span> : null}
                      {l.expired && canWork ? (
                        <Button
                          size="sm"
                          aria-label={`Throw away lot ${l.batchNo}`}
                          onClick={() => {
                            setDiscarding({ s, lot: l });
                          }}
                        >
                          <Trash2 size={13} aria-hidden />
                        </Button>
                      ) : null}
                    </div>
                  ))}
                  {s.lots.length ? null : <span className="h-muted">None</span>}
                </td>
                <td>
                  {s.open ? (
                    <span className={s.openPast ? 'h-late' : ''}>
                      {s.openUseBy ? `Use by ${formatDate(s.openUseBy)}` : 'Open'}
                      {s.openPast ? ' — replace it' : ''}
                    </span>
                  ) : (
                    '—'
                  )}
                </td>
                <td>{s.lastCounted ? formatDate(s.lastCounted) : 'Never'}</td>
                <td className="ta-right h-acts">
                  {canWork ? (
                    <>
                      {s.item.kind === 'QC' || s.item.openDays ? (
                        <Button
                          size="sm"
                          disabled={!s.lots.some((l) => !l.expired && !l.quarantined)}
                          onClick={() => {
                            setOpening(s);
                          }}
                        >
                          <PackageOpen size={14} aria-hidden />
                          Open
                        </Button>
                      ) : null}
                      <Button
                        size="sm"
                        onClick={() => {
                          setUsing(s);
                        }}
                      >
                        Record use
                      </Button>
                      <Button
                        size="sm"
                        disabled={!s.item.active}
                        onClick={() => {
                          setAsking([
                            {
                              shelf: s,
                              packs: suggestedPacks(s, way.get(s.item.id) ?? 0) || 1,
                            },
                          ]);
                        }}
                      >
                        Ask
                      </Button>
                    </>
                  ) : null}
                </td>
              </tr>
            ))}
            {shelf.data.length ? null : (
              <tr>
                <td colSpan={6} className="h-empty">
                  <b>No lab items yet</b>
                  <span>The administrator adds them in the Items tab.</span>
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      {asking ? (
        <AskDialog
          lines={asking}
          busy={ask.isPending}
          onSave={(lines, note) => {
            ask.mutate({ lines, note });
          }}
          onClose={() => {
            setAsking(null);
          }}
        />
      ) : null}
      {using ? (
        <UseDialog
          shelf={using}
          busy={use.isPending}
          onSave={(u) => {
            use.mutate(u);
          }}
          onClose={() => {
            setUsing(null);
          }}
        />
      ) : null}
      {opening ? (
        <ConfirmDialog
          title={`Open ${opening.item.name}?`}
          message={
            opening.item.kind === 'QC'
              ? 'One vial is used up. The vial opened before is marked finished.'
              : 'The pack opened before is marked finished.'
          }
          confirmLabel="Open"
          busy={open.isPending}
          onConfirm={() => {
            open.mutate(opening.item.id);
          }}
          onCancel={() => {
            setOpening(null);
          }}
        />
      ) : null}
      {discarding ? (
        <ConfirmDialog
          title={`Throw away lot ${discarding.lot.batchNo}?`}
          message={`${qtyText(discarding.lot.qty)} ${discarding.s.item.unit} of ${discarding.s.item.name} is taken off the lab's stock as expired. This cannot be undone.`}
          confirmLabel="Throw away"
          tone="danger"
          busy={discard.isPending}
          onConfirm={() => {
            discard.mutate(discarding);
          }}
          onCancel={() => {
            setDiscarding(null);
          }}
        />
      ) : null}
    </>
  );
}

function RequestsTab() {
  const requests = useRequests(true);
  const [receiving, setReceiving] = useState<LabRequest | null>(null);
  const cancel = useAct(cancelRequest, 'Request cancelled.');
  const receive = useAct(
    (v: { id: number; lines: { batchId: number; qty: number }[] }) => receiveRequest(v.id, v.lines),
    'Delivery confirmed.',
    () => {
      setReceiving(null);
    },
  );
  if (requests.isError) return <Failed />;
  if (!requests.data) return <Spinner dark />;
  return (
    <div className="h-tablewrap">
      <table className="h-table">
        <thead>
          <tr>
            <th>Request</th>
            <th>Items</th>
            <th>Status</th>
            <th aria-label="Action" />
          </tr>
        </thead>
        <tbody>
          {requests.data.map((r) => (
            <tr key={r.id}>
              <td>
                <span className="mono">{r.requestNo}</span>
                <div className="h-line">
                  {formatDateTime(r.requestedAt)} · {r.requestedBy}
                </div>
              </td>
              <td>
                {r.lines.map((l) => (
                  <div key={l.itemId}>
                    {l.itemName} — {l.askedQty} {l.unit}
                  </div>
                ))}
                {r.note ? <div className="h-line">{r.note}</div> : null}
              </td>
              <td>
                {REQUEST_TEXT[r.status]}
                {r.answer ? <div className="h-line">Store: {r.answer}</div> : null}
              </td>
              <td className="ta-right">
                {r.status === 'ISSUED' ? (
                  <Button
                    size="sm"
                    variant="primary"
                    onClick={() => {
                      setReceiving(r);
                    }}
                  >
                    Receive
                  </Button>
                ) : r.status === 'REQUESTED' && r.mine ? (
                  <Button
                    size="sm"
                    disabled={cancel.isPending}
                    onClick={() => {
                      cancel.mutate(r.id);
                    }}
                  >
                    Cancel
                  </Button>
                ) : null}
              </td>
            </tr>
          ))}
          {requests.data.length ? null : (
            <tr>
              <td colSpan={4} className="h-empty">
                <b>No requests yet</b>
                <span>Ask the store from the Shelf tab.</span>
              </td>
            </tr>
          )}
        </tbody>
      </table>
      {receiving ? (
        <ReceiveDialog
          request={receiving}
          busy={receive.isPending}
          onSave={(lines) => {
            receive.mutate({ id: receiving.id, lines });
          }}
          onClose={() => {
            setReceiving(null);
          }}
        />
      ) : null}
    </div>
  );
}

const COUNT_TEXT: Record<CountView['status'], string> = {
  MATCHED: 'OK',
  SUBMITTED: 'Shortage — owner to review',
  REVIEWED: 'Reviewed',
};

function CountsTab({ canWork, canReview }: { canWork: boolean; canReview: boolean }) {
  const shelf = useShelf();
  const counts = useQuery({
    queryKey: [...LAB_STOCK_KEY, 'counts'],
    queryFn: ({ signal }) => fetchCounts(signal),
  });
  const [counting, setCounting] = useState(false);
  const [reviewing, setReviewing] = useState<CountView | null>(null);
  const submit = useAct(submitCount, 'Count saved.', () => {
    setCounting(false);
  });
  const review = useAct(
    (v: { id: number; note: string }) => reviewCount(v.id, v.note),
    'Count reviewed.',
    () => {
      setReviewing(null);
    },
  );
  if (counts.isError) return <Failed />;
  if (!counts.data) return <Spinner dark />;
  return (
    <>
      {canWork ? (
        <div className="h-filters">
          <Button
            variant="primary"
            disabled={!shelf.data?.length}
            onClick={() => {
              setCounting(true);
            }}
          >
            <ClipboardCheck size={15} aria-hidden />
            Count the shelf
          </Button>
        </div>
      ) : null}
      <div className="h-tablewrap">
        <table className="h-table">
          <thead>
            <tr>
              <th>Counted</th>
              <th>Item: record → counted</th>
              <th>Result</th>
              <th aria-label="Action" />
            </tr>
          </thead>
          <tbody>
            {counts.data.map((c) => (
              <tr key={c.id}>
                <td>
                  {formatDateTime(c.countedAt)}
                  <div className="h-line">{c.countedBy}</div>
                </td>
                <td>
                  {c.lines.map((l) => (
                    <div key={l.item} className={l.counted < l.system ? 'h-late' : ''}>
                      {l.item}: {qtyText(l.system)} → {qtyText(l.counted)} {l.unit}
                    </div>
                  ))}
                </td>
                <td>
                  <span className={c.status === 'SUBMITTED' ? 'h-warn' : ''}>
                    {COUNT_TEXT[c.status]}
                  </span>
                  {c.reviewNote ? (
                    <div className="h-line">
                      {c.reviewedBy}: {c.reviewNote}
                    </div>
                  ) : null}
                </td>
                <td className="ta-right">
                  {c.status === 'SUBMITTED' && canReview ? (
                    <Button
                      size="sm"
                      variant="primary"
                      onClick={() => {
                        setReviewing(c);
                      }}
                    >
                      Review
                    </Button>
                  ) : null}
                </td>
              </tr>
            ))}
            {counts.data.length ? null : (
              <tr>
                <td colSpan={4} className="h-empty">
                  <b>No counts yet</b>
                  <span>A count sets the record to what is really on the shelf.</span>
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      {counting && shelf.data ? (
        <CountDialog
          shelf={shelf.data}
          busy={submit.isPending}
          onSave={(lines) => {
            submit.mutate(lines);
          }}
          onClose={() => {
            setCounting(false);
          }}
        />
      ) : null}
      {reviewing ? (
        <ConfirmDialog
          title="Review this shortage"
          message="The stock is already set to what was counted. Note what you found out, for example a test run without a bill."
          confirmLabel="Save review"
          reasonLabel="What did you find?"
          busy={review.isPending}
          onConfirm={(note) => {
            review.mutate({ id: reviewing.id, note });
          }}
          onCancel={() => {
            setReviewing(null);
          }}
        />
      ) : null}
    </>
  );
}

function Period({
  from,
  to,
  onChange,
}: {
  from: string;
  to: string;
  onChange: (from: string, to: string) => void;
}) {
  return (
    <>
      <label>
        From{' '}
        <input
          type="date"
          className="input input-sm"
          value={from}
          max={to}
          onChange={(e) => {
            if (e.target.value) onChange(e.target.value, to);
          }}
        />
      </label>
      <label>
        To{' '}
        <input
          type="date"
          className="input input-sm"
          value={to}
          min={from}
          onChange={(e) => {
            if (e.target.value) onChange(from, e.target.value);
          }}
        />
      </label>
    </>
  );
}

function LogTab() {
  const [p, setP] = useState(() => ({ from: dayAgo(7), to: dayAgo(0) }));
  const log = useQuery({
    queryKey: [...LAB_STOCK_KEY, 'log', p],
    queryFn: ({ signal }) => fetchUses(p.from, p.to, signal),
  });
  return (
    <>
      <div className="h-filters">
        <Period
          {...p}
          onChange={(from, to) => {
            setP({ from, to });
          }}
        />
      </div>
      {log.isError ? (
        <Alert tone="danger">{errorText(log.error, 'The log could not be loaded.')}</Alert>
      ) : log.data ? (
        <div className="h-tablewrap">
          <table className="h-table">
            <thead>
              <tr>
                <th>When</th>
                <th>Item</th>
                <th>For</th>
                <th>Quantity</th>
                <th>Tube / note</th>
                <th>By</th>
              </tr>
            </thead>
            <tbody>
              {log.data.map((u) => (
                <tr key={u.id}>
                  <td>{formatDateTime(u.at)}</td>
                  <td>{u.item}</td>
                  <td>{USE_TEXT[u.kind] ?? u.kind}</td>
                  <td>
                    {qtyText(u.qty)} {u.unit}
                    {u.unrecorded > 0 ? (
                      <div className="h-line">{qtyText(u.unrecorded)} without stock on record</div>
                    ) : null}
                  </td>
                  <td>{[u.tube, u.note].filter(Boolean).join(' · ') || '—'}</td>
                  <td>{u.by}</td>
                </tr>
              ))}
              {log.data.length ? null : (
                <tr>
                  <td colSpan={6} className="h-empty">
                    <b>Nothing used in this period</b>
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      ) : (
        <Spinner dark />
      )}
    </>
  );
}

function ItemsTab() {
  const items = useQuery({
    queryKey: [...LAB_STOCK_KEY, 'items'],
    queryFn: ({ signal }) => fetchItems(signal),
  });
  const [editing, setEditing] = useState<LabItem | 'new' | null>(null);
  const save = useAct(
    (v: Parameters<typeof saveItem>[1]) =>
      saveItem(editing !== null && editing !== 'new' ? editing.id : null, v),
    'Lab item saved.',
    () => {
      setEditing(null);
    },
  );
  const active = useAct((i: LabItem) => setItemActive(i, !i.active), 'Lab item saved.');
  if (items.isError) return <Failed />;
  if (!items.data) return <Spinner dark />;
  return (
    <>
      <div className="h-filters">
        <Button
          variant="primary"
          onClick={() => {
            setEditing('new');
          }}
        >
          <Plus size={15} aria-hidden />
          Add lab item
        </Button>
        <span className="h-hint">Which test uses which item is set in Lab Tests.</span>
      </div>
      <div className="h-tablewrap">
        <table className="h-table">
          <thead>
            <tr>
              <th>Item</th>
              <th>Pack</th>
              <th>Stored</th>
              <th>Ask at</th>
              <th>Keep</th>
              <th>Store minimum</th>
              <th aria-label="Action" />
            </tr>
          </thead>
          <tbody>
            {items.data.map((i) => (
              <tr key={i.id}>
                <td>
                  <b>{i.name}</b>
                  <div className="h-line">
                    {KIND_TEXT[i.kind]}
                    {i.container ? ` · ${i.container}` : ''}
                    {i.active ? '' : ' · Stopped'}
                  </div>
                </td>
                <td>
                  {i.packSize} {i.unit} / {i.packLabel}
                </td>
                <td>{STORAGE_TEXT[i.storage]}</td>
                <td>{i.askLevel}</td>
                <td>{i.keepLevel}</td>
                <td>{i.storeMin}</td>
                <td className="ta-right h-acts">
                  <Button
                    size="sm"
                    onClick={() => {
                      setEditing(i);
                    }}
                  >
                    Change
                  </Button>
                  <Button
                    size="sm"
                    disabled={active.isPending}
                    onClick={() => {
                      active.mutate(i);
                    }}
                  >
                    {i.active ? 'Stop' : 'Use again'}
                  </Button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {editing ? (
        <ItemDialog
          item={editing === 'new' ? null : editing}
          busy={save.isPending}
          onSave={(f) => {
            save.mutate(f);
          }}
          onClose={() => {
            setEditing(null);
          }}
        />
      ) : null}
    </>
  );
}

const USED_HEAD = [
  'Item',
  'Billed',
  'Run',
  'Used for tests',
  'QC',
  'Repeat',
  'Waste',
  'Count loss',
  'Unexplained',
  'Efficiency %',
];

function UsedTab() {
  const [p, setP] = useState(() => ({ from: dayAgo(30), to: dayAgo(0) }));
  const used = useQuery({
    queryKey: [...LAB_STOCK_KEY, 'used', p],
    queryFn: ({ signal }) => fetchUsed(p.from, p.to, signal),
  });
  return (
    <>
      <div className="h-filters">
        <Period
          {...p}
          onChange={(from, to) => {
            setP({ from, to });
          }}
        />
        <Button
          size="sm"
          disabled={!used.data?.length}
          onClick={() => {
            downloadCsv(`lab-used-vs-billed-${p.from}-${p.to}.csv`, [
              USED_HEAD,
              ...(used.data ?? []).map((u) => [
                u.item,
                u.totals.billed,
                u.totals.run,
                u.totals.used,
                u.totals.qc,
                u.totals.repeat,
                u.totals.waste,
                u.totals.countLoss,
                u.unexplained,
                u.efficiency,
              ]),
            ]);
          }}
        >
          <Download size={14} aria-hidden />
          Export CSV
        </Button>
        <span className="h-hint">
          A count loss or unexplained use can mean a test was run without a bill.
        </span>
      </div>
      {used.isError ? (
        <Alert tone="danger">{errorText(used.error, 'The figures could not be loaded.')}</Alert>
      ) : used.data ? (
        <div className="h-tablewrap">
          <table className="h-table">
            <thead>
              <tr>
                {USED_HEAD.map((h) => (
                  <th key={h}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {used.data.map((u) => (
                <tr key={u.itemId}>
                  <td>
                    <b>{u.item}</b>
                    <div className="h-line">{u.unit}</div>
                  </td>
                  <td>{qtyText(u.totals.billed)}</td>
                  <td>{qtyText(u.totals.run)}</td>
                  <td>{qtyText(u.totals.used)}</td>
                  <td>{qtyText(u.totals.qc)}</td>
                  <td>{qtyText(u.totals.repeat)}</td>
                  <td>{qtyText(u.totals.waste)}</td>
                  <td className={u.totals.countLoss > 0 ? 'h-late' : ''}>
                    {qtyText(u.totals.countLoss)}
                  </td>
                  <td className={u.unexplained > 0 ? 'h-late' : ''}>{qtyText(u.unexplained)}</td>
                  <td>{u.efficiency === null ? '—' : qtyText(u.efficiency)}</td>
                </tr>
              ))}
              {used.data.length ? null : (
                <tr>
                  <td colSpan={10} className="h-empty">
                    <b>No lab tests or use in this period</b>
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      ) : (
        <Spinner dark />
      )}
    </>
  );
}
