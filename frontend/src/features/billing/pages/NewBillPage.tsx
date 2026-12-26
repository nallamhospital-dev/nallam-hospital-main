import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ClipboardPlus, FileText, Receipt, Search, Syringe, Trash2, UserRound } from 'lucide-react';
import { useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import { LabRequestCard } from '@/features/lab/components/LabRequestCard';
import { EMPTY_REQUEST, type LabRequest } from '@/features/lab/request';
import { PayPanel } from '@/features/payments/components/PayPanel';
import { EMPTY_PAY, partOf, type PayState } from '@/features/payments/pay';
import { fetchPatient, type PatientRow } from '@/features/patient/api';
import {
  categoryLabel,
  fetchAdvised,
  SERVICES_KEY,
  type ServiceItem,
} from '@/features/services/api';
import { ShiftNotice } from '@/features/shifts/components/ShiftNotice';
import { ApiRequestError } from '@/shared/api/http';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { useToast } from '@/shared/hooks/useToast';
import { formatRupees } from '@/shared/lib/format';
import { wholeOrZero, wholeProblem } from '@/shared/lib/wholeNumber';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { PageHeader } from '@/shared/ui/PageHeader';
import { QuantityInput } from '@/shared/ui/QuantityInput';
import {
  BILLS_KEY,
  billKey,
  createBill,
  fetchBillDoctors,
  fetchLabTestsOf,
  searchTariff,
  type RequestedBy,
  type TariffOption,
} from '../api';
import { PatientPicker } from '../components/PatientPicker';

interface Item {
  option: TariffOption;
  /** As typed; the row says what is wrong with it. */
  qty: string;
  /** Doctor-advised order items this line bills, so the bill reuses them (D-056). */
  requestItems: number[];
}

const MAX_QTY = 100;
const least = (i: Item) => Math.max(1, i.requestItems.length);
const plusOne = (qty: string) => String(Math.min(MAX_QTY, wholeOrZero(qty) + 1));
const round2 = (n: number) => Math.round(n * 100) / 100;

/**
 * New Bill (demo billing-walkin.js): a registered patient who comes for a service or a test, paid
 * now or later. Saving goes straight to the printout, so a busy counter bills and prints in one step.
 * No discount field: only IP bills take a discount (D-050).
 */
export function NewBillPage() {
  const navigate = useNavigate();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [params] = useSearchParams();
  const wanted = params.get('patient');
  // Undefined until somebody picks or changes the patient; the link's patient is used until then.
  const [picked, setPatient] = useState<PatientRow | null>();
  const linked = useQuery({
    queryKey: ['patients', wanted],
    queryFn: ({ signal }) => fetchPatient(wanted ?? '', signal),
    enabled: wanted !== null,
  });
  const patient = picked === undefined ? (linked.data ?? null) : picked;
  const [items, setItems] = useState<Item[]>([]);
  const [source, setSource] = useState<RequestedBy>('PATIENT');
  const [doctor, setDoctor] = useState('');
  const [doctorId, setDoctorId] = useState<number | null>(null);
  const [lab, setLab] = useState<LabRequest>(EMPTY_REQUEST);
  const changeLab = (change: Partial<LabRequest>) => {
    setLab((x) => ({ ...x, ...change }));
  };
  const [collect, setCollect] = useState(true);
  const [pay, setPay] = useState<PayState>(EMPTY_PAY);
  const [q, setQ] = useState('');
  const needle = useDebouncedValue(q.trim(), 200);

  const options = useQuery({
    queryKey: ['bills', 'tariff', needle],
    queryFn: ({ signal }) => searchTariff(needle, signal),
    staleTime: 60_000,
  });

  const doctors = useQuery({
    queryKey: ['bills', 'doctors'],
    queryFn: fetchBillDoctors,
    staleTime: 300_000,
  });
  const ids = items.map((i) => i.option.id).sort((a, b) => a - b);
  const labTests = useQuery({
    queryKey: ['bills', 'lab-tests', ids],
    queryFn: () => fetchLabTestsOf(ids),
    enabled: ids.length > 0,
    placeholderData: keepPreviousData,
  });
  const billed = items.flatMap((i) => {
    const t = labTests.data?.find((x) => x.tariffId === i.option.id);
    return t ? [{ ...t, name: i.option.name }] : [];
  });

  const advised = useQuery({
    queryKey: [...SERVICES_KEY, 'advised', patient?.id],
    queryFn: () => fetchAdvised(patient?.id ?? 0),
    enabled: patient !== null,
  });
  const taken = new Set(items.flatMap((i) => i.requestItems));
  const waiting = (advised.data ?? []).filter((a) => !taken.has(a.id));

  const gross = round2(items.reduce((t, i) => t + i.option.rate * wholeOrZero(i.qty), 0));
  const wrongQty = items.some((i) => wholeProblem(i.qty, least(i), MAX_QTY) !== null);
  const payable = Math.round(gross);

  const save = useMutation({
    mutationFn: () => {
      if (!patient) throw new Error('Select a registered patient first.');
      return createBill({
        patientId: patient.id,
        requestedBy: source,
        outsideDoctor: doctor,
        doctorId,
        lines: items.map((i) => ({
          tariffId: i.option.id,
          qty: Number(i.qty),
          ...(i.requestItems.length ? { requestItems: i.requestItems } : {}),
        })),
        payment: collect && payable > 0 ? [partOf(pay, payable)] : null,
        lab: billed.length
          ? {
              priority: lab.priority,
              clinicalNotes: lab.clinicalNotes.trim() || null,
              prescriptionFileId: source === 'OUTSIDE' ? (lab.prescription?.fileId ?? null) : null,
              consent: billed.some((t) => t.consentRequired) ? lab.consent : null,
              pregnant: lab.pregnant,
            }
          : null,
      });
    },
    onSuccess: (bill) => {
      queryClient.setQueryData(billKey(bill.id), bill);
      void queryClient.invalidateQueries({ queryKey: BILLS_KEY });
      toast(`${bill.billNo} saved.`, 'success');
      void navigate(`/billing/print/${String(bill.id)}?auto=1`);
    },
  });
  const error = save.error
    ? save.error instanceof ApiRequestError || save.error instanceof Error
      ? save.error.message
      : 'Could not save the bill.'
    : null;

  const add = (o: TariffOption) => {
    setItems((xs) => {
      const found = xs.find((x) => x.option.id === o.id);
      return found
        ? xs.map((x) => (x.option.id === o.id ? { ...x, qty: plusOne(x.qty) } : x))
        : [...xs, { option: o, qty: '1', requestItems: [] }];
    });
    setQ('');
  };

  const addAdvised = (a: ServiceItem) => {
    if (a.tariffId === null) return;
    const by = doctors.data?.find((x) => x.name === a.doctor);
    if (by) {
      setSource('DOCTOR');
      setDoctorId(by.id);
    }
    const option: TariffOption = {
      id: a.tariffId,
      code: a.code,
      name: a.name,
      group: categoryLabel(a.category),
      rate: a.rate ?? 0,
    };
    setItems((xs) => {
      const found = xs.find((x) => x.option.id === option.id);
      if (!found) return [...xs, { option, qty: '1', requestItems: [a.id] }];
      const requestItems = [...found.requestItems, a.id];
      return xs.map((x) =>
        x === found
          ? {
              ...x,
              requestItems,
              qty: String(Math.max(wholeOrZero(x.qty), requestItems.length)),
            }
          : x,
      );
    });
  };

  return (
    <>
      <PageHeader subtitle="Bill a registered patient who comes only for a service: ECG, injection, dressing, nebulisation, or a test on an outside doctor's prescription." />
      <ShiftNotice />
      <div className="grid grid-3-1">
        <div className="col-stack">
          <section className="card">
            <header className="card-head">
              <div>
                <h2>
                  <UserRound className="ic-inline" aria-hidden="true" /> 1 · Patient
                </h2>
                <p className="muted small">Search by name, Patient ID or mobile.</p>
              </div>
            </header>
            <div className="card-body">
              {patient ? (
                <div className="row-between">
                  <div>
                    <strong>{patient.fullName}</strong>
                    <span className="muted small">
                      {' '}
                      · {patient.uhid} · {patient.ageText} · {patient.mobile}
                    </span>
                  </div>
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => {
                      setPatient(null);
                      // The attached prescription, consent and answers belong to that patient.
                      setLab(EMPTY_REQUEST);
                      setItems((xs) => xs.map((x) => ({ ...x, requestItems: [] })));
                    }}
                  >
                    Change
                  </Button>
                </div>
              ) : (
                <PatientPicker onPick={setPatient} />
              )}
            </div>
          </section>
          {waiting.length ? (
            <section className="card">
              <header className="card-head">
                <div>
                  <h2>
                    <ClipboardPlus className="ic-inline" aria-hidden="true" /> Advised by the doctor
                    — not billed yet
                  </h2>
                  <p className="muted small">Add them here so nothing is billed twice.</p>
                </div>
              </header>
              <div className="card-body">
                <ul className="pick-list">
                  {waiting.map((a) => (
                    <li key={a.id}>
                      <button
                        type="button"
                        className="btn btn-ghost btn-block"
                        onClick={() => {
                          addAdvised(a);
                        }}
                      >
                        <strong>{a.name}</strong>
                        <span className="muted small">
                          {' '}
                          · {a.doctor ?? a.orderedBy} · {formatRupees(a.rate ?? 0)} · Add
                        </span>
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            </section>
          ) : null}
          <section className="card">
            <header className="card-head">
              <div>
                <h2>
                  <Syringe className="ic-inline" aria-hidden="true" /> 2 · Services
                </h2>
                <p className="muted small">Rates come from Doctors, Beds &amp; Tariff.</p>
              </div>
            </header>
            <div className="card-body">
              <div className="search">
                <Search aria-hidden="true" />
                <input
                  className="input"
                  type="search"
                  aria-label="Find service"
                  placeholder="Add service or test — type a name or code…"
                  value={q}
                  onChange={(e) => {
                    setQ(e.target.value);
                  }}
                />
              </div>
              {q.trim() && options.data ? (
                <ul className="pick-list mt-1">
                  {options.data.slice(0, 8).map((o) => (
                    <li key={o.id}>
                      <button
                        type="button"
                        className="btn btn-ghost btn-block"
                        onClick={() => {
                          add(o);
                        }}
                      >
                        <strong>{o.name}</strong>
                        <span className="muted small">
                          {' '}
                          · {o.group} · {formatRupees(o.rate)}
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
                      <th>Service</th>
                      <th>Qty</th>
                      <th className="ta-right">Rate</th>
                      <th className="ta-right">Amount</th>
                      <th />
                    </tr>
                  </thead>
                  <tbody>
                    {items.length ? (
                      items.map((i, k) => (
                        <tr key={i.option.id}>
                          <td>
                            {i.option.name}
                            <div className="cell-sub">{i.option.code}</div>
                          </td>
                          <td>
                            <QuantityInput
                              label={`Quantity of ${i.option.name}`}
                              min={least(i)}
                              max={MAX_QTY}
                              value={i.qty}
                              onChange={(qty) => {
                                setItems((xs) => xs.map((x, j) => (j === k ? { ...x, qty } : x)));
                              }}
                            />
                          </td>
                          <td className="ta-right">{formatRupees(i.option.rate)}</td>
                          <td className="ta-right">
                            {formatRupees(i.option.rate * wholeOrZero(i.qty))}
                          </td>
                          <td className="ta-right">
                            <Button
                              variant="ghost"
                              size="sm"
                              aria-label={`Remove ${i.option.name}`}
                              onClick={() => {
                                setItems((xs) => xs.filter((_, j) => j !== k));
                              }}
                            >
                              <Trash2 aria-hidden="true" />
                            </Button>
                          </td>
                        </tr>
                      ))
                    ) : (
                      <tr>
                        <td colSpan={5}>
                          <span className="muted small">
                            No services yet — add from the search above.
                          </span>
                        </td>
                      </tr>
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          </section>
          <section className="card">
            <header className="card-head">
              <h2>
                <FileText className="ic-inline" aria-hidden="true" /> 3 · Requested by
              </h2>
            </header>
            <div className="card-body">
              <div className="seg" role="group" aria-label="Requested by">
                {(
                  [
                    ['PATIENT', "Patient's own request"],
                    ['DOCTOR', 'Our doctor'],
                    ['OUTSIDE', "Outside doctor's prescription"],
                  ] as const
                ).map(([id, label]) => (
                  <button
                    key={id}
                    type="button"
                    className={source === id ? 'seg-btn active' : 'seg-btn'}
                    aria-pressed={source === id}
                    onClick={() => {
                      setSource(id);
                    }}
                  >
                    {label}
                  </button>
                ))}
              </div>
              {source === 'DOCTOR' ? (
                <div className="field mt-1">
                  <label htmlFor="our-doctor">
                    Doctor <span className="req">*</span>
                  </label>
                  <select
                    id="our-doctor"
                    className="input"
                    value={doctorId ?? ''}
                    onChange={(e) => {
                      setDoctorId(e.target.value ? Number(e.target.value) : null);
                    }}
                  >
                    <option value="">Choose the doctor…</option>
                    {doctors.data?.map((x) => (
                      <option key={x.id} value={x.id}>
                        {x.name} · {x.department}
                      </option>
                    ))}
                  </select>
                </div>
              ) : null}
              {source === 'OUTSIDE' ? (
                <div className="field mt-1">
                  <label htmlFor="outside-doctor">
                    Outside doctor <span className="req">*</span>
                  </label>
                  <input
                    id="outside-doctor"
                    className="input"
                    maxLength={100}
                    placeholder="e.g. Dr. S. Kumar, City Clinic"
                    value={doctor}
                    onChange={(e) => {
                      setDoctor(e.target.value);
                    }}
                  />
                </div>
              ) : null}
            </div>
          </section>
          {billed.length ? (
            <LabRequestCard
              tests={billed}
              patient={patient}
              source={source}
              value={lab}
              onChange={changeLab}
            />
          ) : null}
        </div>
        <aside>
          <div className="sticky-side">
            <div className="summary-box">
              <h3>Bill</h3>
              {items.map((i) => (
                <div className="summary-row" key={i.option.id}>
                  <span>
                    {i.option.name}
                    {wholeOrZero(i.qty) > 1 ? ` × ${i.qty}` : ''}
                  </span>
                  <b>{formatRupees(i.option.rate * wholeOrZero(i.qty))}</b>
                </div>
              ))}
              <div className="summary-row total">
                <span>Payable</span>
                <span>{formatRupees(payable)}</span>
              </div>
            </div>
            <section className="card mt-2">
              <div className="card-body">
                {error ? <Alert tone="danger">{error}</Alert> : null}
                {payable > 0 ? (
                  <>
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
                    {collect ? (
                      <PayPanel amount={payable} label="Amount" value={pay} onChange={setPay} />
                    ) : null}
                  </>
                ) : null}
                <Button
                  variant="primary"
                  size="lg"
                  block
                  busy={save.isPending}
                  disabled={wrongQty}
                  onClick={() => {
                    save.mutate();
                  }}
                >
                  <Receipt aria-hidden="true" />
                  {collect && payable > 0 ? 'Create bill, collect & print' : 'Create bill'}
                </Button>
              </div>
            </section>
          </div>
        </aside>
      </div>
    </>
  );
}
