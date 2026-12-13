import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  ArrowLeft,
  ArrowRight,
  Check,
  FileUp,
  PackageCheck,
  Save,
  Search,
  Trash2,
} from 'lucide-react';
import { useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { useToast } from '@/shared/hooks/useToast';
import { formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  discardDraft,
  fetchDrafts,
  fetchSuppliers,
  parseBillCsv,
  problem,
  receiveGrn,
  saveDraft,
  searchItems,
  STORE_KEY,
  ymd,
  type Option,
} from '../api';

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
  rows?: Row[];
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
  const [unmatched, setUnmatched] = useState<string[]>([]);
  const [importing, setImporting] = useState(false);
  const [step, setStep] = useState(1);
  const [supplierId, setSupplierId] = useState(saved.supplierId ?? '');
  const [invoiceNo, setInvoiceNo] = useState(saved.invoiceNo ?? '');
  const [invoiceDate, setInvoiceDate] = useState(() => saved.invoiceDate ?? ymd(new Date()));
  const [docsNote, setDocsNote] = useState(
    saved.docsNote ?? 'Invoice copy received with the delivery',
  );
  const [rows, setRows] = useState<Row[]>(saved.rows ?? []);
  const [q, setQ] = useState('');
  const needle = useDebouncedValue(q.trim(), 200);
  const suppliers = useQuery({ queryKey: [...STORE_KEY, 'suppliers'], queryFn: fetchSuppliers });
  const items = useQuery({
    queryKey: [...STORE_KEY, 'items', needle],
    queryFn: ({ signal }) => searchItems(needle, signal),
    enabled: needle.length >= 2,
  });

  const keep = useMutation({
    mutationFn: () => {
      const title = `${suppliers.data?.find((x) => String(x.id) === supplierId)?.name ?? 'Supplier'} · ${invoiceNo || 'no invoice no'}`;
      return saveDraft(
        draftId,
        title,
        JSON.stringify({ supplierId, invoiceNo, invoiceDate, docsNote, rows }),
      );
    },
    onSuccess: (d) => {
      setDraftId(d.id);
      void queryClient.invalidateQueries({ queryKey: [...STORE_KEY, 'drafts'] });
      toast('Draft saved. Find it under Received Stock → Drafts.', 'success');
    },
  });

  const importCsv = async (file: File) => {
    setImporting(true);
    const parsed = parseBillCsv(await file.text());
    const missing: string[] = [];
    const found: Row[] = [];
    for (const [k, r] of parsed.entries()) {
      const hits = await searchItems(r.item);
      const item = hits.find((h) => h.code?.toLowerCase() === r.item.toLowerCase()) ?? hits[0];
      if (!item) {
        missing.push(r.item);
        continue;
      }
      found.push({
        key: Date.now() + k,
        item,
        batchNo: r.batchNo,
        mfgDate: r.mfgDate,
        expiryDate: r.expiryDate,
        invoiceQty: r.invoiceQty,
        receivedQty: r.receivedQty,
        rate: r.rate,
        mrp: r.mrp,
      });
    }
    setRows((xs) => [...xs, ...found]);
    setUnmatched(
      parsed.length ? missing : ['No header row with an item and a quantity column was found'],
    );
    setImporting(false);
  };

  const post = useMutation({
    mutationFn: () =>
      receiveGrn({
        supplierId: Number(supplierId),
        invoiceNo,
        invoiceDate,
        docsNote,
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
    if (r.expiryDate && r.expiryDate <= soon)
      out.push(`Line ${String(i + 1)}: expires within 30 days`);
    const inv = num(r.invoiceQty);
    if (inv > 0 && Math.abs(num(r.receivedQty) - inv) / inv > 0.1)
      out.push(`Line ${String(i + 1)}: received differs from the invoice by more than 10%`);
    return out;
  });
  const supplier = suppliers.data?.find((s) => String(s.id) === supplierId);
  const billReady =
    supplierId !== '' && invoiceNo.trim() !== '' && invoiceDate !== '' && docsNote.trim() !== '';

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
                className="input"
                maxLength={40}
                value={invoiceNo}
                onChange={(e) => {
                  setInvoiceNo(e.target.value);
                }}
              />
            </div>
            <div className="field col-3">
              <label htmlFor="grn-date">
                Invoice date <span className="req">*</span>
              </label>
              <input
                id="grn-date"
                className="input"
                type="date"
                max={ymd(new Date())}
                value={invoiceDate}
                onChange={(e) => {
                  setInvoiceDate(e.target.value);
                }}
              />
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
            <div className="row mb-1">
              <label className="btn btn-secondary">
                <FileUp aria-hidden="true" />
                {importing ? 'Reading…' : 'Import CSV'}
                <input
                  type="file"
                  accept=".csv,text/csv"
                  className="sr-only"
                  aria-label="Import CSV"
                  onChange={(e) => {
                    const f = e.target.files?.[0];
                    if (f) void importCsv(f);
                    e.target.value = '';
                  }}
                />
              </label>
              <span className="muted small">
                Excel: save the supplier&apos;s sheet as CSV first.
              </span>
            </div>
            {unmatched.length ? (
              <Alert tone="warning">
                Not matched to an item — add these by hand: {unmatched.join(', ')}
              </Alert>
            ) : null}
            <div className="search">
              <Search aria-hidden="true" />
              <input
                className="input"
                type="search"
                aria-label="Find item"
                placeholder="Add item — type a name or code…"
                value={q}
                onChange={(e) => {
                  setQ(e.target.value);
                }}
              />
            </div>
            {needle.length >= 2 && items.data ? (
              <ul className="pick-list mt-1">
                {items.data.slice(0, 8).map((o) => (
                  <li key={o.id}>
                    <button
                      type="button"
                      className="btn btn-ghost btn-block"
                      onClick={() => {
                        setRows((xs) => [
                          ...xs,
                          {
                            key: Date.now() + xs.length,
                            item: o,
                            batchNo: '',
                            mfgDate: '',
                            expiryDate: '',
                            invoiceQty: '',
                            receivedQty: '',
                            rate: '',
                            mrp: '',
                          },
                        ]);
                        setQ('');
                      }}
                    >
                      <strong>{o.name}</strong>
                      <span className="muted small">
                        {' '}
                        · {o.type} · {o.unit}
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            ) : null}
            <div className="table-scroll mt-1">
              <table className="table dense">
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
              disabled={step === 1 ? !billReady : rows.length === 0}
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
