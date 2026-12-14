import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ClipboardList, Pill, Receipt, ScanLine, Search, Trash2, UserRound } from 'lucide-react';
import { useState } from 'react';
import { useNavigate } from 'react-router';
import { PatientPicker } from '@/features/billing/components/PatientPicker';
import { PayPanel } from '@/features/payments/components/PayPanel';
import { EMPTY_PAY, partOf, type PayState } from '@/features/payments/pay';
import type { PatientRow } from '@/features/patient/api';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { formatDate, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { PageHeader } from '@/shared/ui/PageHeader';
import {
  createSale,
  fetchPrescriptions,
  PHARMACY_KEY,
  saleKey,
  scanCode,
  searchShelf,
  type ShelfItem,
} from '../api';

interface Line {
  item: ShelfItem;
  batchId: number | null;
  qty: number;
  orderItemId: number | null;
  dosage: string | null;
}

const round2 = (n: number) => Math.round(n * 100) / 100;

/** First expiry first, or the one batch the pharmacist picked: the server sells the same way. */
function amountOf(l: Line): number {
  const batches = l.batchId
    ? l.item.batches.filter((b) => b.batchId === l.batchId)
    : l.item.batches;
  let left = l.qty;
  let total = 0;
  for (const b of batches) {
    const take = Math.min(left, b.qty);
    total += take * b.mrp;
    left -= take;
    if (left <= 0) break;
  }
  return round2(total);
}

/**
 * Pharmacy Sale (demo pharmacy.js POS): a registered patient with the doctor's prescription, or a
 * walk-in customer who pays in full. Scan a batch sticker or search; stock is taken first expiry first.
 */
export function PharmacySalePage() {
  const navigate = useNavigate();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [mode, setMode] = useState<'PATIENT' | 'WALKIN'>('PATIENT');
  const [patient, setPatient] = useState<PatientRow | null>(null);
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [lines, setLines] = useState<Line[]>([]);
  const [q, setQ] = useState('');
  const [scan, setScan] = useState('');
  const [scanError, setScanError] = useState<string | null>(null);
  const [collect, setCollect] = useState(true);
  const [pay, setPay] = useState<PayState>(EMPTY_PAY);
  const needle = useDebouncedValue(q.trim(), 200);

  const found = useQuery({
    queryKey: [...PHARMACY_KEY, 'shelf', needle],
    queryFn: ({ signal }) => searchShelf(needle, signal),
    enabled: needle.length >= 2,
  });
  const rx = useQuery({
    queryKey: [...PHARMACY_KEY, 'rx', patient?.id],
    queryFn: ({ signal }) => fetchPrescriptions(patient?.id ?? 0, signal),
    enabled: patient !== null,
  });

  const total = Math.round(lines.reduce((t, l) => t + amountOf(l), 0));
  const mustPay = mode === 'WALKIN' || collect;

  const add = (item: ShelfItem, batchId: number | null = null) => {
    setLines((xs) => {
      const at = xs.findIndex(
        (x) => x.item.itemId === item.itemId && x.batchId === batchId && !x.orderItemId,
      );
      if (at >= 0) return xs.map((x, j) => (j === at ? { ...x, qty: x.qty + 1 } : x));
      return [...xs, { item, batchId, qty: 1, orderItemId: null, dosage: null }];
    });
    setQ('');
  };

  const importRx = async () => {
    const all = rx.data?.flatMap((p) => p.items) ?? [];
    const pulled: Line[] = [];
    for (const it of all) {
      if (lines.some((l) => l.orderItemId === it.orderItemId)) continue;
      const shelf = await searchShelf(it.itemName);
      const item = shelf.find((s) => s.itemId === it.itemId);
      if (item) {
        pulled.push({
          item,
          batchId: null,
          qty: Math.min(it.qty, item.available),
          orderItemId: it.orderItemId,
          dosage: it.dosage,
        });
      }
    }
    setLines((xs) => [...xs, ...pulled.filter((l) => l.qty > 0)]);
    if (pulled.length < all.length)
      toast('Some prescribed medicines are not on the shelf.', 'warning');
  };

  const onScan = async () => {
    const code = scan.trim();
    if (!code) return;
    setScanError(null);
    try {
      const hit = await scanCode(code);
      if (hit) add(hit.item, hit.batchId);
      setScan('');
    } catch {
      setScanError(`Nothing on the shelf matches "${code}".`);
    }
  };

  const save = useMutation({
    mutationFn: () =>
      createSale({
        ...(mode === 'PATIENT' && patient
          ? { patientId: patient.id }
          : { customerName: name.trim(), customerPhone: phone.trim() }),
        lines: lines.map((l) => ({
          itemId: l.item.itemId,
          qty: l.qty,
          ...(l.batchId ? { batchId: l.batchId } : {}),
          ...(l.orderItemId ? { orderItemId: l.orderItemId } : {}),
        })),
        payment: mustPay && total > 0 ? [partOf(pay, total)] : [],
      }),
    onSuccess: (sale) => {
      queryClient.setQueryData(saleKey(sale.id), sale);
      void queryClient.invalidateQueries({ queryKey: PHARMACY_KEY });
      toast(`${sale.billNo} saved.`, 'success');
      void navigate(`/pharmacy/print/${String(sale.id)}?auto=1`);
    },
  });

  const rxCount = rx.data?.reduce((t, p) => t + p.items.length, 0) ?? 0;
  return (
    <>
      <PageHeader subtitle="Sell to a registered patient (with the doctor's prescription) or to a walk-in customer." />
      <div className="grid grid-3-1">
        <div className="col-stack">
          <section className="card">
            <header className="card-head">
              <h2>
                <UserRound className="ic-inline" aria-hidden="true" /> 1 · Customer
              </h2>
              <div className="seg" role="group" aria-label="Customer">
                {(
                  [
                    ['PATIENT', 'Registered patient'],
                    ['WALKIN', 'Walk-in'],
                  ] as const
                ).map(([id, label]) => (
                  <button
                    key={id}
                    type="button"
                    className={mode === id ? 'seg-btn active' : 'seg-btn'}
                    aria-pressed={mode === id}
                    onClick={() => {
                      setMode(id);
                      setLines([]);
                    }}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </header>
            <div className="card-body">
              {mode === 'WALKIN' ? (
                <div className="grid grid-2">
                  <div className="field">
                    <label htmlFor="ph-name">
                      Name <span className="req">*</span>
                    </label>
                    <input
                      id="ph-name"
                      className="input"
                      maxLength={100}
                      value={name}
                      onChange={(e) => {
                        setName(e.target.value);
                      }}
                    />
                  </div>
                  <div className="field">
                    <label htmlFor="ph-phone">Mobile</label>
                    <input
                      id="ph-phone"
                      className="input"
                      inputMode="numeric"
                      maxLength={10}
                      value={phone}
                      onChange={(e) => {
                        setPhone(e.target.value.replace(/\D/g, ''));
                      }}
                    />
                  </div>
                </div>
              ) : patient ? (
                <div className="row-between">
                  <div>
                    <strong>{patient.fullName}</strong>
                    <span className="muted small">
                      {' '}
                      · {patient.uhid} · {patient.ageYears}y · {patient.mobile}
                    </span>
                  </div>
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => {
                      setPatient(null);
                      setLines([]);
                    }}
                  >
                    Change
                  </Button>
                </div>
              ) : (
                <PatientPicker onPick={setPatient} />
              )}
              {patient && mode === 'PATIENT' && rxCount > 0 ? (
                <Alert tone="info">
                  <div className="row-between">
                    <span>
                      <ClipboardList className="ic-inline" aria-hidden="true" /> {rxCount}{' '}
                      prescribed {rxCount === 1 ? 'medicine' : 'medicines'} waiting
                      {rx.data?.[0]?.doctorName ? ` from ${rx.data[0].doctorName}` : ''}.
                    </span>
                    <Button
                      size="sm"
                      variant="primary"
                      onClick={() => {
                        void importRx();
                      }}
                    >
                      Add prescription
                    </Button>
                  </div>
                </Alert>
              ) : null}
            </div>
          </section>
          <section className="card">
            <header className="card-head">
              <h2>
                <Pill className="ic-inline" aria-hidden="true" /> 2 · Medicines
              </h2>
            </header>
            <div className="card-body">
              <div className="grid grid-2">
                <div className="search">
                  <Search aria-hidden="true" />
                  <input
                    className="input"
                    type="search"
                    aria-label="Find medicine"
                    placeholder="Search medicine name or code…"
                    value={q}
                    onChange={(e) => {
                      setQ(e.target.value);
                    }}
                  />
                </div>
                <form
                  className="search"
                  onSubmit={(e) => {
                    e.preventDefault();
                    void onScan();
                  }}
                >
                  <ScanLine aria-hidden="true" />
                  <input
                    className="input"
                    aria-label="Scan barcode"
                    placeholder="Scan batch sticker or item code, then Enter"
                    value={scan}
                    onChange={(e) => {
                      setScan(e.target.value);
                    }}
                  />
                </form>
              </div>
              {scanError ? <Alert tone="warning">{scanError}</Alert> : null}
              {needle.length >= 2 && found.data ? (
                <ul className="pick-list mt-1">
                  {found.data.length ? (
                    found.data.slice(0, 8).map((it) => (
                      <li key={it.itemId}>
                        <button
                          type="button"
                          className="btn btn-ghost btn-block"
                          disabled={it.available <= 0}
                          onClick={() => {
                            add(it);
                          }}
                        >
                          <strong>{it.name}</strong>
                          <span className="muted small">
                            {' '}
                            · {it.available} {it.unit} on shelf
                            {it.batches[0]
                              ? ` · MRP ${formatRupees(it.batches[0].mrp)} · exp ${formatDate(it.batches[0].expiryDate)}`
                              : ''}
                          </span>
                        </button>
                      </li>
                    ))
                  ) : (
                    <li className="muted small">Nothing on the pharmacy shelf matches.</li>
                  )}
                </ul>
              ) : null}
              <div className="table-scroll mt-1">
                <table className="table dense">
                  <thead>
                    <tr>
                      <th>Medicine</th>
                      <th>Batch</th>
                      <th>Qty</th>
                      <th className="ta-right">Amount</th>
                      <th />
                    </tr>
                  </thead>
                  <tbody>
                    {lines.length ? (
                      lines.map((l, k) => {
                        const set = (patch: Partial<Line>) => {
                          setLines((xs) => xs.map((x, j) => (j === k ? { ...x, ...patch } : x)));
                        };
                        const max = l.batchId
                          ? (l.item.batches.find((b) => b.batchId === l.batchId)?.qty ?? 0)
                          : l.item.available;
                        return (
                          <tr
                            key={`${String(l.item.itemId)}-${String(l.batchId)}-${String(l.orderItemId)}`}
                          >
                            <td>
                              <span className="strong">{l.item.name}</span>
                              {l.dosage ? <div className="cell-sub">{l.dosage}</div> : null}
                            </td>
                            <td>
                              <select
                                className="input input-sm"
                                aria-label={`Batch of ${l.item.name}`}
                                value={l.batchId ?? ''}
                                onChange={(e) => {
                                  set({ batchId: e.target.value ? Number(e.target.value) : null });
                                }}
                              >
                                <option value="">First expiry first</option>
                                {l.item.batches.map((b) => (
                                  <option key={b.batchId} value={b.batchId}>
                                    {b.batchNo} · exp {formatDate(b.expiryDate)} · {b.qty} left
                                  </option>
                                ))}
                              </select>
                              {l.item.batches[0]?.expiringSoon ? (
                                <Badge tone="warning">Expiring soon</Badge>
                              ) : null}
                            </td>
                            <td>
                              <input
                                className="input input-sm"
                                type="number"
                                min={1}
                                max={max}
                                aria-label={`Quantity of ${l.item.name}`}
                                value={l.qty}
                                onChange={(e) => {
                                  set({
                                    qty: Math.max(1, Math.floor(Number(e.target.value) || 1)),
                                  });
                                }}
                              />
                              {l.qty > max ? <div className="cell-sub">Only {max} left</div> : null}
                            </td>
                            <td className="ta-right">{formatRupees(amountOf(l))}</td>
                            <td className="ta-right">
                              <Button
                                variant="ghost"
                                size="sm"
                                aria-label={`Remove ${l.item.name}`}
                                onClick={() => {
                                  setLines((xs) => xs.filter((_, j) => j !== k));
                                }}
                              >
                                <Trash2 aria-hidden="true" />
                              </Button>
                            </td>
                          </tr>
                        );
                      })
                    ) : (
                      <tr>
                        <td colSpan={5}>
                          <span className="muted small">
                            No medicines yet — scan or search above.
                          </span>
                        </td>
                      </tr>
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          </section>
        </div>
        <aside>
          <div className="sticky-side">
            <div className="summary-box">
              <h3>Bill</h3>
              <div className="summary-row">
                <span>Items</span>
                <b>{lines.length}</b>
              </div>
              <div className="summary-row total">
                <span>Payable (MRP, GST included)</span>
                <span>{formatRupees(total)}</span>
              </div>
            </div>
            <section className="card mt-2">
              <div className="card-body">
                {save.error ? (
                  <Alert tone="danger">{errorText(save.error, 'Could not save the sale.')}</Alert>
                ) : null}
                {mode === 'PATIENT' && total > 0 ? (
                  <label className="switch mb-1">
                    <input
                      type="checkbox"
                      checked={collect}
                      onChange={(e) => {
                        setCollect(e.target.checked);
                      }}
                    />
                    <span>Collect now</span>
                  </label>
                ) : null}
                {mustPay && total > 0 ? (
                  <PayPanel amount={total} label="Amount" value={pay} onChange={setPay} />
                ) : null}
                <Button
                  variant="primary"
                  size="lg"
                  block
                  busy={save.isPending}
                  disabled={!lines.length || (mode === 'PATIENT' ? !patient : !name.trim())}
                  onClick={() => {
                    save.mutate();
                  }}
                >
                  <Receipt aria-hidden="true" />
                  {mustPay ? 'Collect & print' : 'Save bill'}
                </Button>
              </div>
            </section>
          </div>
        </aside>
      </div>
    </>
  );
}
