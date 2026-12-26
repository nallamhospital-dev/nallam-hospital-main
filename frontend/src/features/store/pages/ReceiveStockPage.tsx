import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, ArrowRight, Check, PackageCheck, Save, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import { useToast } from '@/shared/hooks/useToast';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { useUnsavedGuard } from '@/shared/hooks/useUnsavedGuard';
import { formatDate, formatRupees, today } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { LeaveDialog } from '@/shared/ui/LeaveDialog';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  checkInvoice,
  discardDraft,
  fetchDrafts,
  fetchPrices,
  fetchSuppliers,
  matchNames,
  problem,
  receiveGrn,
  saveDraft,
  STORE_KEY,
  ymd,
  type Option,
} from '../api';
import { toLines, type Line } from '../billCheck';
import { readBillFile } from '../billFile';
import { billDiffers, billedTotal, priceChange, priceDoubt, type PriceChange } from '../billMoney';
import { BillDrop } from '../components/BillDrop';
import { BillReview, type Reviewing } from '../components/BillReview';
import { ItemFinder } from '../components/ItemFinder';

interface Row {
  key: number;
  item: Option;
  batchNo: string;
  mfgDate: string;
  expiryDate: string;
  invoiceQty: string;
  receivedQty: string;
  rate: string;
  mrp: string;
}

const STEPS = [
  ['Bill', 'Supplier and invoice'],
  ['Items', 'What arrived'],
  ['Check & post', 'Totals and warnings'],
] as const;

const num = (v: string) => Number(v) || 0;

interface Saved {
  supplierId?: string;
  invoiceNo?: string;
  invoiceDate?: string;
  docsNote?: string;
  billTotal?: string;
  rows?: Row[];
}

function Moved({ change }: { change: PriceChange }) {
  return (
    <span className={change.up ? 'price-up' : 'price-down'}>
      {change.up ? '▲' : '▼'} {change.pct ? `${change.pct}%` : change.up ? 'higher' : 'lower'}
    </span>
  );
}

function Was({ change }: { change: PriceChange | undefined }) {
  if (!change) return null;
  return (
    <div
      className="price-was"
      title={`Last bought on ${formatDate(change.date)} from ${change.supplier}`}
    >
      was {formatRupees(change.last)} <Moved change={change} />
    </div>
  );
}

/** Receive Stock (demo grn.js renderWizard): bill, items, then check and post in three steps. */
export function ReceiveStockPage() {
  const [params] = useSearchParams();
  const wanted = params.get('draft');
  const drafts = useQuery({
    queryKey: [...STORE_KEY, 'drafts'],
    queryFn: fetchDrafts,
    enabled: wanted != null,
  });
  if (wanted == null) return <GrnWizard draftId={null} saved={{}} />;
  if (!drafts.data)
    return drafts.isError ? (
      <Alert tone="danger">The draft could not be loaded.</Alert>
    ) : (
      <Spinner dark />
    );
  const d = drafts.data.find((x) => String(x.id) === wanted);
  if (!d) return <Alert tone="warning">This draft no longer exists.</Alert>;
  return <GrnWizard key={d.id} draftId={d.id} saved={JSON.parse(d.payload) as Saved} />;
}

function GrnWizard({ draftId: startDraft, saved }: { draftId: number | null; saved: Saved }) {
  const navigate = useNavigate();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [draftId, setDraftId] = useState<number | null>(startDraft);
  const [review, setReview] = useState<Reviewing | null>(null);
  const [step, setStep] = useState(1);
  const [supplierId, setSupplierId] = useState(saved.supplierId ?? '');
  const [invoiceNo, setInvoiceNo] = useState(saved.invoiceNo ?? '');
  const [invoiceDate, setInvoiceDate] = useState(() => saved.invoiceDate ?? today());
  const [docsNote, setDocsNote] = useState(
    saved.docsNote ?? 'Invoice copy received with the delivery',
  );
  const [billTotal, setBillTotal] = useState(saved.billTotal ?? '');
  const [rows, setRows] = useState<Row[]>(saved.rows ?? []);
  const suppliers = useQuery({ queryKey: [...STORE_KEY, 'suppliers'], queryFn: fetchSuppliers });
  const typedBill = JSON.stringify({
    supplierId,
    invoiceNo,
    invoiceDate,
    docsNote,
    billTotal,
    rows,
  });
  const [kept, setKept] = useState(typedBill);
  const guard = useUnsavedGuard(typedBill !== kept || review != null);
  const lateNo = useDebouncedValue(invoiceNo.trim(), 300);
  const invoice = useQuery({
    queryKey: [...STORE_KEY, 'invoice', supplierId, lateNo],
    queryFn: () => checkInvoice(Number(supplierId), lateNo),
    enabled: supplierId !== '' && lateNo !== '',
  });
  const alreadyIn = lateNo === invoiceNo.trim() && invoice.data?.received === true;
  const futureDate = invoiceDate > today();
  const keep = useMutation({
    mutationFn: async () => {
      const title = `${suppliers.data?.find((x) => String(x.id) === supplierId)?.name ?? 'Supplier'} · ${invoiceNo || 'no invoice no'}`;
      const sent = typedBill;
      return { draft: await saveDraft(draftId, title, sent), sent };
    },
    onSuccess: ({ draft: d, sent }) => {
      setKept(sent);
      setDraftId(d.id);
      void queryClient.invalidateQueries({ queryKey: [...STORE_KEY, 'drafts'] });
      toast('Draft saved. Find it under Received Stock → Drafts.', 'success');
    },
  });

  const importBill = useMutation({
    mutationFn: async (file: File): Promise<Reviewing> => {
      const { rows: found, unread, lab } = await readBillFile(file);
      const matches = await matchNames(
        Number(supplierId),
        found.map(({ name, code }) => ({ name, code })),
      );
      return { fileName: file.name, unread, lab, lines: toLines(found, matches) };
    },
    onSuccess: setReview,
  });
  const addLines = (lines: Line[]) => {
    setRows((xs) => {
      const next = Math.max(0, ...xs.map((x) => x.key)) + 1;
      return [
        ...xs,
        ...lines.flatMap((l, i) =>
          l.item
            ? [
                {
                  key: next + i,
                  item: l.item,
                  batchNo: l.row.batchNo,
                  mfgDate: l.row.mfgDate,
                  expiryDate: l.row.expiryDate,
                  invoiceQty: l.row.invoiceQty,
                  receivedQty: l.row.receivedQty,
                  rate: l.row.rate,
                  mrp: l.row.mrp,
                },
              ]
            : [],
        ),
      ];
    });
    toast(
      `${String(lines.length)} ${lines.length === 1 ? 'item' : 'items'} added to the bill.`,
      'success',
    );
  };

  const typed = num(billTotal);
  const ids = [...new Set(rows.map((r) => r.item.id))].sort((a, b) => a - b);
  const prices = useQuery({
    queryKey: [...STORE_KEY, 'prices', ids],
    queryFn: () => fetchPrices(ids),
    enabled: ids.length > 0,
    placeholderData: keepPreviousData,
  });
  const priceOf = new Map((prices.data ?? []).map((p) => [p.itemId, p]));
  const changes = rows.flatMap((r, i) => {
    const change = priceChange(r.rate, priceOf.get(r.item.id));
    return change
      ? [{ key: r.key, line: i + 1, name: r.item.name, rate: num(r.rate), change }]
      : [];
  });
  const changeOf = new Map(changes.map((c) => [c.key, c.change]));
  const higher = changes.filter((c) => c.change.up).length;
  const priced = ids.every((id) => priceOf.has(id));
  const expected = billedTotal(rows, priceOf);
  const diff = typed > 0 && priced ? typed - expected : null;

  const post = useMutation({
    mutationFn: () =>
      receiveGrn({
        supplierId: Number(supplierId),
        invoiceNo,
        invoiceDate,
        docsNote,
        billTotal: typed > 0 ? typed.toFixed(2) : null,
        lines: rows.map((r) => ({
          itemId: r.item.id,
          batchNo: r.batchNo,
          mfgDate: r.mfgDate || null,
          expiryDate: r.expiryDate || null,
          invoiceQty: r.invoiceQty,
          receivedQty: r.receivedQty,
          rate: r.rate,
          mrp: r.mrp || null,
        })),
      }),
    onSuccess: (g) => {
      guard.release();
      if (draftId != null) void discardDraft(draftId);
      void queryClient.invalidateQueries({ queryKey: STORE_KEY });
      toast(
        g.status === 'POSTED'
          ? `${g.grnNo} posted to the Central Store.`
          : `${g.grnNo} saved — waiting for the owner's approval.`,
        g.status === 'POSTED' ? 'success' : 'info',
      );
      void navigate(`/grn/${String(g.id)}`);
    },
  });

  const update = (key: number, patch: Partial<Row>) => {
    setRows((xs) => xs.map((r) => (r.key === key ? { ...r, ...patch } : r)));
  };
  const subtotal = rows.reduce((t, r) => t + num(r.receivedQty) * num(r.rate), 0);
  const [soon] = useState(() => ymd(new Date(Date.now() + 30 * 86_400_000)));
  const warnings = rows.flatMap((r, i) => {
    const out: string[] = [];
    if (r.expiryDate && r.expiryDate <= today())
      out.push(`Line ${String(i + 1)}: already expired on ${formatDate(r.expiryDate)}`);
    else if (r.expiryDate && r.expiryDate <= soon)
      out.push(`Line ${String(i + 1)}: expires within 30 days`);
    const inv = num(r.invoiceQty);
    if (inv > 0 && Math.abs(num(r.receivedQty) - inv) / inv > 0.1)
      out.push(`Line ${String(i + 1)}: received differs from the invoice by more than 10%`);
    return out;
  });
  const doubts = rows.flatMap((r, i) => {
    const doubt = priceDoubt(r.rate, r.mrp);
    return doubt
      ? [
          `Line ${String(i + 1)}, ${r.item.name}: ${
            num(r.rate) === 0
              ? 'the rate is ₹0'
              : `MRP ${formatRupees(num(r.mrp))} is below the rate ${formatRupees(num(r.rate))}`
          }`,
        ]
      : [];
  });
  const supplier = suppliers.data?.find((s) => String(s.id) === supplierId);
  const billReady =
    supplierId !== '' &&
    invoiceNo.trim() !== '' &&
    invoiceDate !== '' &&
    docsNote.trim() !== '' &&
    !alreadyIn &&
    !futureDate;

  return (
    <>
      <PageHeader subtitle="Every unit enters the hospital here, from the supplier's bill. Posted bills are locked; mistakes are fixed by a stock correction." />
      <div className="stepper grn-stepper">
        {STEPS.map(([t, s], i) => (
          <button
            key={t}
            type="button"
            className={`step ${step === i + 1 ? 'active' : ''} ${step > i + 1 ? 'done' : ''}`}
            onClick={() => {
              if (i + 1 < step) setStep(i + 1);
            }}
          >
            <span className="step-num">{step > i + 1 ? <Check aria-hidden="true" /> : i + 1}</span>
            <span className="step-txt">
              <strong>{t}</strong>
              <small>{s}</small>
            </span>
          </button>
        ))}
      </div>
      <LeaveDialog
        guard={guard}
        message="This bill is not saved. Stay here and press Save draft to keep it."
      />
      {problem(post.error) ? <Alert tone="danger">{problem(post.error)}</Alert> : null}
      {step === 1 ? (
        <section className="card">
          <header className="card-head">
            <h2>1 · Supplier&apos;s bill</h2>
          </header>
          <div className="card-body form-grid">
            <div className="field col-6">
              <label htmlFor="grn-supplier">
                Supplier <span className="req">*</span>
              </label>
              <select
                id="grn-supplier"
                className="input"
                value={supplierId}
                onChange={(e) => {
                  setSupplierId(e.target.value);
                }}
              >
                <option value="">Choose supplier…</option>
                {suppliers.data?.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name}
                    {s.type === 'INACTIVE' ? ' (inactive)' : ''}
                  </option>
                ))}
              </select>
            </div>
            <div className="field col-3">
              <label htmlFor="grn-invoice">
                Invoice no <span className="req">*</span>
              </label>
              <input
                id="grn-invoice"
                className={alreadyIn ? 'input is-invalid' : 'input'}
                maxLength={40}
                value={invoiceNo}
                onChange={(e) => {
                  setInvoiceNo(e.target.value);
                }}
              />
              {alreadyIn ? (
                <div className="field-error">This supplier&apos;s invoice is already received.</div>
              ) : null}
            </div>
            <div className="field col-3">
              <label htmlFor="grn-date">
                Invoice date <span className="req">*</span>
              </label>
              <input
                id="grn-date"
                className={futureDate ? 'input is-invalid' : 'input'}
                type="date"
                max={today()}
                value={invoiceDate}
                onChange={(e) => {
                  setInvoiceDate(e.target.value);
                }}
              />
              {futureDate ? (
                <div className="field-error">The invoice date cannot be in the future.</div>
              ) : null}
            </div>
            <div className="field col-12">
              <label htmlFor="grn-docs">
                Invoice copy / documents <span className="req">*</span>
              </label>
              <input
                id="grn-docs"
                className="input"
                maxLength={200}
                value={docsNote}
                onChange={(e) => {
                  setDocsNote(e.target.value);
                }}
              />
              <div className="field-hint">
                Where the invoice copy is, or when it will be uploaded.
              </div>
            </div>
          </div>
        </section>
      ) : null}
      {step === 2 ? (
        <section className="card">
          <header className="card-head">
            <h2>2 · Items received</h2>
            <span className="inv-cnt">{rows.length}</span>
          </header>
          <div className="card-body">
            {review ? (
              <BillReview
                bill={review}
                supplierId={Number(supplierId)}
                onAdd={addLines}
                onClose={() => {
                  setReview(null);
                }}
              />
            ) : (
              <>
                {importBill.error ? <Alert tone="danger">{problem(importBill.error)}</Alert> : null}
                <BillDrop busy={importBill.isPending} onFile={importBill.mutate} />
                <p className="bi-or small">Or add the items one by one:</p>
                <ItemFinder
                  label="Find item"
                  placeholder="Add item — type a name or code…"
                  onPick={(item) => {
                    setRows((xs) => [
                      ...xs,
                      {
                        key: Math.max(0, ...xs.map((x) => x.key)) + 1,
                        item,
                        batchNo: '',
                        mfgDate: '',
                        expiryDate: '',
                        invoiceQty: '',
                        receivedQty: '',
                        rate: '',
                        mrp: '',
                      },
                    ]);
                  }}
                />
              </>
            )}
            {changes.length ? (
              <Alert tone="warning">
                <strong>
                  {changes.length} {changes.length === 1 ? 'price has' : 'prices have'} changed
                </strong>{' '}
                since the last purchase: {higher} higher, {changes.length - higher} lower. Look
                under the Rate box. You can still continue.
              </Alert>
            ) : null}
            {prices.isError ? (
              <Alert tone="info">
                The last prices could not be loaded, so price changes are not shown. You can still
                continue.
              </Alert>
            ) : null}
            {review && !rows.length ? null : (
              <div className="table-scroll mt-1">
                <table className="table dense bill-lines">
                  <thead>
                    <tr>
                      <th>Item</th>
                      <th>Batch</th>
                      <th>Mfg</th>
                      <th>Expiry</th>
                      <th>Invoice qty</th>
                      <th>Received</th>
                      <th>Rate</th>
                      <th>MRP</th>
                      <th className="ta-right">Amount</th>
                      <th />
                    </tr>
                  </thead>
                  <tbody>
                    {rows.length ? (
                      rows.map((r) => (
                        <tr key={r.key}>
                          <td>
                            {r.item.name}
                            <div className="cell-sub">
                              {r.item.type} · {r.item.unit}
                            </div>
                          </td>
                          {(
                            [
                              ['batchNo', 'text', 'Batch'],
                              ['mfgDate', 'date', 'Mfg date'],
                              ['expiryDate', 'date', 'Expiry'],
                              ['invoiceQty', 'number', 'Invoice qty'],
                              ['receivedQty', 'number', 'Received qty'],
                              ['rate', 'number', 'Rate'],
                              ['mrp', 'number', 'MRP'],
                            ] as const
                          ).map(([field, type, label]) => (
                            <td key={field}>
                              <input
                                className="input input-sm"
                                type={type}
                                aria-label={`${label} for ${r.item.name}`}
                                value={r[field]}
                                onChange={(e) => {
                                  update(r.key, { [field]: e.target.value });
                                }}
                              />
                              {field === 'rate' ? <Was change={changeOf.get(r.key)} /> : null}
                              {field === 'mrp' && priceDoubt(r.rate, r.mrp) ? (
                                <div className="price-doubt">{priceDoubt(r.rate, r.mrp)}</div>
                              ) : null}
                            </td>
                          ))}
                          <td className="ta-right">
                            {formatRupees(num(r.receivedQty) * num(r.rate))}
                          </td>
                          <td>
                            <Button
                              variant="ghost"
                              size="sm"
                              aria-label={`Remove ${r.item.name}`}
                              onClick={() => {
                                setRows((xs) => xs.filter((x) => x.key !== r.key));
                              }}
                            >
                              <Trash2 aria-hidden="true" />
                            </Button>
                          </td>
                        </tr>
                      ))
                    ) : (
                      <tr>
                        <td colSpan={10} className="muted small">
                          No items yet — add from the search above.
                        </td>
                      </tr>
                    )}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </section>
      ) : null}
      {step === 3 ? (
        <section className="card">
          <header className="card-head">
            <h2>3 · Check &amp; post</h2>
          </header>
          <div className="card-body">
            <div className="close-check">
              <div className="kv">
                <span>Supplier</span>
                <strong>{supplier?.name ?? ''}</strong>
              </div>
              <div className="kv">
                <span>Invoice</span>
                <strong>
                  {invoiceNo} · {invoiceDate}
                </strong>
              </div>
              <div className="kv">
                <span>Lines</span>
                <strong>{rows.length}</strong>
              </div>
              <div className="kv total">
                <span>Value before GST</span>
                <strong>{formatRupees(subtotal)}</strong>
              </div>
            </div>
            <p className="muted small mt-1">
              GST is added from each item&apos;s rate in the Item List.
            </p>
            <div className="bill-total">
              <label htmlFor="grn-total">Total printed on the supplier&apos;s bill, with GST</label>
              <input
                id="grn-total"
                className="input"
                type="number"
                min="0"
                step="0.01"
                placeholder="Optional"
                value={billTotal}
                onChange={(e) => {
                  setBillTotal(e.target.value);
                }}
              />
              {priced ? (
                <span className="muted small">
                  The billed quantities come to {formatRupees(expected)} with GST.
                </span>
              ) : null}
            </div>
            {diff == null ? null : billDiffers(diff) ? (
              <Alert tone="warning">
                <strong>The total does not match.</strong> The supplier&apos;s bill is{' '}
                {formatRupees(Math.abs(diff))} {diff > 0 ? 'more' : 'less'} than these lines. You
                can still post it: the bill will be marked so it can be checked later.
              </Alert>
            ) : (
              <Alert tone="success">The total matches the supplier&apos;s bill.</Alert>
            )}
            {changes.length ? (
              <div className="price-changes">
                <h3>Price changes ({changes.length})</h3>
                <div className="table-scroll bi-scroll">
                  <table className="table dense">
                    <thead>
                      <tr>
                        <th>Line</th>
                        <th>Item</th>
                        <th>Last purchase</th>
                        <th className="ta-right">Last rate</th>
                        <th className="ta-right">This bill</th>
                        <th className="ta-right">Change</th>
                      </tr>
                    </thead>
                    <tbody>
                      {[...changes]
                        .sort((a, b) => b.rate - b.change.last - (a.rate - a.change.last))
                        .map((c) => (
                          <tr key={c.key}>
                            <td>{c.line}</td>
                            <td>{c.name}</td>
                            <td>
                              {formatDate(c.change.date)}
                              <div className="cell-sub">{c.change.supplier}</div>
                            </td>
                            <td className="ta-right">{formatRupees(c.change.last)}</td>
                            <td className="ta-right">{formatRupees(c.rate)}</td>
                            <td className="ta-right">
                              <Moved change={c.change} />
                            </td>
                          </tr>
                        ))}
                    </tbody>
                  </table>
                </div>
              </div>
            ) : null}
            {doubts.length ? (
              <Alert tone="warning">
                <strong>Please check {doubts.length === 1 ? 'this price' : 'these prices'}.</strong>{' '}
                {doubts.join('; ')}. You can still post it.
              </Alert>
            ) : null}
            {supplier?.type === 'INACTIVE' || warnings.length ? (
              <Alert tone="warning">
                This bill goes to the owner for approval before stock moves:{' '}
                {[
                  ...(supplier?.type === 'INACTIVE' ? ['supplier is inactive'] : []),
                  ...warnings,
                ].join('; ')}
              </Alert>
            ) : (
              <Alert tone="info">Posting adds the stock to the Central Store at once.</Alert>
            )}
          </div>
        </section>
      ) : null}
      <div className="wizard-foot grn-wiz-foot">
        <div className="row">
          <Button
            variant="secondary"
            busy={keep.isPending}
            disabled={supplierId === ''}
            onClick={() => {
              keep.mutate();
            }}
          >
            <Save aria-hidden="true" />
            Save draft
          </Button>
        </div>
        <div className="row">
          <Button
            variant="secondary"
            disabled={step === 1}
            onClick={() => {
              setStep((s) => s - 1);
            }}
          >
            <ArrowLeft aria-hidden="true" />
            Back
          </Button>
          {step < 3 ? (
            <Button
              variant="primary"
              disabled={step === 1 ? !billReady : rows.length === 0 || review != null}
              onClick={() => {
                setStep((s) => s + 1);
              }}
            >
              {step === 1 ? 'Next: Add Items' : 'Next: Check & Post'}
              <ArrowRight aria-hidden="true" />
            </Button>
          ) : (
            <Button
              variant="primary"
              busy={post.isPending}
              onClick={() => {
                post.mutate();
              }}
            >
              <PackageCheck aria-hidden="true" />
              Post to Central Store
            </Button>
          )}
        </div>
      </div>
    </>
  );
}
