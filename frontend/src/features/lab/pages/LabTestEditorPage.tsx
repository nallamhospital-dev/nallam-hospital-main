import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Activity,
  CircleAlert,
  CircleCheck,
  Eye,
  FlaskConical,
  History,
  IndianRupee,
  ListChecks,
  PauseCircle,
  PlayCircle,
  Receipt,
  Save,
} from 'lucide-react';
import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { useUnsavedGuard } from '@/shared/hooks/useUnsavedGuard';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { EmptyState } from '@/shared/ui/EmptyState';
import { LeaveDialog } from '@/shared/ui/LeaveDialog';
import { Spinner } from '@/shared/ui/Spinner';
import { Switch } from '@/shared/ui/Switch';
import {
  addLabTest,
  changeLabTest,
  CONTAINER,
  fetchLabTest,
  fetchLabTestVersions,
  LAB_TESTS_KEY,
  offerLabTest,
  type Container,
  type LabTest,
} from '../api';
import { KitsCard } from '../components/KitsCard';
import { ResultRows } from '../components/ResultRows';
import { Tube } from '../components/Tube';
import { DEPARTMENTS, draftProblem, SAMPLES, toBody, toDraft, type TestDraft } from '../draft';

const problem = (e: unknown) =>
  e instanceof ApiRequestError ? e.message : 'The server could not be reached. Try again.';

function Preview({ d }: { d: TestDraft }) {
  return (
    <div className="tm-preview">
      <div className="tm-pv-h">
        {d.name || 'Test name'}
        <small>
          {d.sampleType}
          {d.method ? ` · ${d.method}` : ''}
        </small>
      </div>
      <table className="tm-pv">
        <thead>
          <tr>
            <th>Investigation</th>
            <th>Result</th>
            <th>Unit</th>
            <th>Normal range</th>
          </tr>
        </thead>
        <tbody>
          {d.parameters.map((p) => (
            <tr key={p.key}>
              <td>{p.name}</td>
              <td className="muted">—</td>
              <td>{p.unit}</td>
              <td>{p.kind === 'TEXT' ? p.expected : `${p.low || '?'} – ${p.high || '?'}`}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {d.note ? <p className="tm-pv-note">Note: {d.note}</p> : null}
      <p className="tm-pv-foot">
        <Receipt aria-hidden="true" />
        Reception: <b>{d.price ? formatRupees(Number(d.price)) : '₹ —'}</b> · ready in{' '}
        {d.tatHours || '—'} h · {CONTAINER[d.container].name}
      </p>
    </div>
  );
}

function ChangeHistory({ id, version }: { id: number; version: number }) {
  const query = useQuery({
    queryKey: [...LAB_TESTS_KEY, id, 'versions', version],
    queryFn: () => fetchLabTestVersions(id),
  });
  return (
    <section className="sid-card">
      <header className="sid-card-head">
        <h2>
          <History aria-hidden="true" />
          Change history
        </h2>
      </header>
      <ol className="sid-tl tm-hist">
        {query.data?.map((h) => (
          <li key={h.version}>
            <span>{h.version}</span>
            <div>
              <strong>{h.reason}</strong>
              {h.changes.map((c) => (
                <small key={c} className="tm-chg">
                  {c}
                </small>
              ))}
              <small>
                {formatDateTime(h.at)} · {h.by}
              </small>
            </div>
          </li>
        ))}
        {query.data?.length === 0 ? (
          <li>
            <div>
              <small>No changes since the system was set up.</small>
            </div>
          </li>
        ) : null}
      </ol>
      {query.isError ? <Alert tone="danger">The history could not be loaded.</Alert> : null}
    </section>
  );
}

function Editor({ saved, edit }: { saved: LabTest | null; edit: boolean }) {
  const navigate = useNavigate();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [start] = useState(() => toDraft(saved));
  const [d, setD] = useState(start);
  const [reason, setReason] = useState('');
  const [asked, setAsked] = useState<'price' | 'offer' | null>(null);
  const dirty = d !== start;
  const guard = useUnsavedGuard(dirty);
  const set = (change: Partial<TestDraft>) => {
    setD((x) => ({ ...x, ...change }));
  };

  const landed = (t: LabTest, message: string) => {
    toast(message, 'success');
    queryClient.setQueryData([...LAB_TESTS_KEY, String(t.id)], t);
    void queryClient.invalidateQueries({ queryKey: LAB_TESTS_KEY, exact: true });
    guard.release();
    setAsked(null);
    if (!saved) void navigate(`/lab/tests/${String(t.id)}`, { replace: true });
  };
  const save = useMutation({
    mutationFn: () =>
      saved
        ? changeLabTest(saved.id, saved.version, reason.trim(), toBody(d))
        : addLabTest(toBody(d)),
    onSuccess: (t) => {
      landed(
        t,
        saved
          ? `${t.test.name} saved. Reception and the lab see it now.`
          : `${t.test.name} added. Reception can bill it now.`,
      );
    },
    onError: () => {
      setAsked(null);
    },
  });
  const offer = useMutation({
    mutationFn: (why: string) =>
      offerLabTest(saved?.id ?? 0, saved?.version ?? 0, why, !saved?.active),
    onSuccess: (t) => {
      landed(
        t,
        t.active ? 'The test is offered again.' : 'Test stopped; it can no longer be billed.',
      );
    },
  });

  const wrong =
    draftProblem(d) ??
    (saved && dirty && !reason.trim() ? 'Write the reason for this change.' : null);
  const samples = SAMPLES.some((s) => s.sample === d.sampleType)
    ? SAMPLES
    : [...SAMPLES, { sample: d.sampleType, container: d.container }];
  const submit = () => {
    if (saved && Number(d.price) !== saved.test.price) setAsked('price');
    else save.mutate();
  };

  return (
    <div className="tm-ed">
      <LeaveDialog guard={guard} message="Your changes to this test are not saved." />
      <div className="tm-main">
        <section className="sid-card">
          <header className="sid-card-head">
            <h2>
              <FlaskConical aria-hidden="true" />
              Test details
            </h2>
            {saved ? (
              <span className="muted small">
                Version {saved.version}
                {saved.updatedBy
                  ? ` · last changed ${formatDateTime(saved.updatedAt)} by ${saved.updatedBy}`
                  : ''}
              </span>
            ) : null}
          </header>
          <div className="tm-form">
            <div className="field tm-c8">
              <label htmlFor="t-name">
                Test name <span className="req">*</span>
              </label>
              <input
                id="t-name"
                className="input"
                maxLength={150}
                placeholder="e.g. Serum Calcium"
                value={d.name}
                disabled={!edit}
                onChange={(e) => {
                  set({ name: e.target.value });
                }}
              />
            </div>
            <div className="field tm-c4">
              <label htmlFor="t-code">
                Short code <span className="req">*</span>
              </label>
              <input
                id="t-code"
                className="input mono"
                maxLength={12}
                placeholder="e.g. CALCIUM"
                value={d.code}
                disabled={!edit}
                onChange={(e) => {
                  set({ code: e.target.value.toUpperCase().replaceAll(/\s/g, '') });
                }}
              />
              <small className="field-hint">Printed on tube labels</small>
            </div>
            <div className="field tm-c4">
              <label htmlFor="t-dept">
                Department <span className="req">*</span>
              </label>
              <input
                id="t-dept"
                className="input"
                list="t-depts"
                maxLength={60}
                placeholder="Choose or type"
                value={d.department}
                disabled={!edit}
                onChange={(e) => {
                  set({ department: e.target.value });
                }}
              />
              <datalist id="t-depts">
                {DEPARTMENTS.map((x) => (
                  <option key={x} value={x} />
                ))}
              </datalist>
            </div>
            <div className="field tm-c4">
              <label htmlFor="t-price">
                Price (₹) <span className="req">*</span>
              </label>
              <input
                id="t-price"
                className="input"
                type="number"
                min={0}
                step="any"
                value={d.price}
                disabled={!edit}
                onChange={(e) => {
                  set({ price: e.target.value });
                }}
              />
              <small className="field-hint">Reception bills this amount</small>
            </div>
            <div className="field tm-c4">
              <label htmlFor="t-tat">
                Report ready in (hours) <span className="req">*</span>
              </label>
              <input
                id="t-tat"
                className="input"
                type="number"
                min={1}
                max={720}
                value={d.tatHours}
                disabled={!edit}
                onChange={(e) => {
                  set({ tatHours: e.target.value });
                }}
              />
              <small className="field-hint">Printed as the report date on the bill</small>
            </div>
            <div className="field tm-c6">
              <label htmlFor="t-sample">
                Sample type <span className="req">*</span>
              </label>
              <select
                id="t-sample"
                className="input"
                value={d.sampleType}
                disabled={!edit}
                onChange={(e) => {
                  const s = samples.find((x) => x.sample === e.target.value);
                  if (s) set({ sampleType: s.sample, container: s.container });
                }}
              >
                {samples.map((s) => (
                  <option key={s.sample}>{s.sample}</option>
                ))}
              </select>
              <small className="field-hint">
                Tests with the same sample and tube share one tube
              </small>
            </div>
            <div className="field tm-c6">
              <span className="label">Tube / container</span>
              <div className="tm-tubes" role="group" aria-label="Tube / container">
                {(Object.keys(CONTAINER) as Container[]).map((c) => (
                  <button
                    key={c}
                    type="button"
                    className={d.container === c ? 'tm-tubeopt active' : 'tm-tubeopt'}
                    aria-pressed={d.container === c}
                    disabled={!edit}
                    onClick={() => {
                      set({ container: c });
                    }}
                  >
                    <Tube container={c} />
                    <span>{CONTAINER[c].name}</span>
                  </button>
                ))}
              </div>
            </div>
            <div className="field tm-c6">
              <label htmlFor="t-method">
                Method <span className="muted">(optional, printed on the report)</span>
              </label>
              <input
                id="t-method"
                className="input"
                maxLength={100}
                placeholder="e.g. Automated analyser, Rapid card"
                value={d.method}
                disabled={!edit}
                onChange={(e) => {
                  set({ method: e.target.value });
                }}
              />
            </div>
            <div className="field tm-c6">
              <label htmlFor="t-note">
                Note under the result <span className="muted">(optional)</span>
              </label>
              <input
                id="t-note"
                className="input"
                maxLength={300}
                placeholder="e.g. Fasting sample of 10–12 hours preferred"
                value={d.note}
                disabled={!edit}
                onChange={(e) => {
                  set({ note: e.target.value });
                }}
              />
            </div>
            <div className="tm-c12 tm-rules">
              <Switch
                checked={d.rxRequired}
                disabled={!edit}
                onChange={(rxRequired) => {
                  set({ rxRequired });
                }}
              >
                <span>
                  <strong>Prescription needed</strong>
                  <small>Cannot be billed on the patient&apos;s own request</small>
                </span>
              </Switch>
              <Switch
                checked={d.consentRequired}
                disabled={!edit}
                onChange={(consentRequired) => {
                  set({ consentRequired });
                }}
              >
                <span>
                  <strong>Signed consent needed</strong>
                  <small>Reception fills the consent form before billing</small>
                </span>
              </Switch>
              <Switch
                checked={d.confidential}
                disabled={!edit}
                onChange={(confidential) => {
                  set({ confidential });
                }}
              >
                <span>
                  <strong>Confidential result</strong>
                  <small>e.g. HIV: handed over in person only, hidden from non-lab staff</small>
                </span>
              </Switch>
            </div>
            <div className="field tm-c6">
              <label htmlFor="t-notify">Notifiable disease</label>
              <select
                id="t-notify"
                className="input"
                value={d.notifiable}
                disabled={!edit}
                onChange={(e) => {
                  set({ notifiable: e.target.value });
                }}
              >
                <option value="">No — not notifiable</option>
                <option value="TB">TB — notify on Ni-kshay</option>
                <option value="IDSP">IDSP — notify to IHIP</option>
              </select>
            </div>
          </div>
        </section>
        <section className="sid-card">
          <header className="sid-card-head">
            <h2>
              <ListChecks aria-hidden="true" />
              What the report shows
            </h2>
            <span className="muted small">
              One row per result. Add age / sex / pregnancy ranges where the normal values differ.
            </span>
          </header>
          <ResultRows
            rows={d.parameters}
            edit={edit}
            onChange={(parameters) => {
              set({ parameters });
            }}
          />
        </section>
        {edit ? (
          <>
            {save.error ? <Alert tone="danger">{problem(save.error)}</Alert> : null}
            <div className="tm-bar">
              <div className="tm-bar-msg">
                {wrong ? (
                  <span className="tm-err">
                    <CircleAlert aria-hidden="true" />
                    {wrong}
                  </span>
                ) : dirty ? (
                  <span className="tm-ok">
                    <CircleCheck aria-hidden="true" />
                    Ready to save
                  </span>
                ) : null}
              </div>
              {saved ? (
                <input
                  className="input"
                  aria-label="Reason for this change"
                  maxLength={300}
                  placeholder="Reason for this change (required)"
                  value={reason}
                  onChange={(e) => {
                    setReason(e.target.value);
                  }}
                />
              ) : null}
              <Link className="btn btn-secondary" to="/lab/tests">
                Cancel
              </Link>
              <Button
                variant="primary"
                busy={save.isPending}
                disabled={!dirty || wrong !== null}
                onClick={submit}
              >
                <Save aria-hidden="true" />
                {saved ? 'Save changes' : 'Add test'}
              </Button>
            </div>
          </>
        ) : null}
        {saved ? <KitsCard tariffId={saved.id} canEdit={edit} /> : null}
      </div>
      <aside className="tm-side">
        <section className="sid-card">
          <header className="sid-card-head">
            <h2>
              <Eye aria-hidden="true" />
              Report preview
            </h2>
          </header>
          <Preview d={d} />
        </section>
        {saved ? (
          <>
            <section className="sid-card">
              <header className="sid-card-head">
                <h2>
                  <Activity aria-hidden="true" />
                  Status
                </h2>
                <span className={`lx-status lx-st-${saved.active ? 'success' : 'muted'}`}>
                  <i />
                  {saved.active ? 'Offered' : 'Stopped'}
                </span>
              </header>
              {edit ? (
                <div className="tm-side-act mt-1">
                  <Button
                    variant={saved.active ? 'ghost' : 'secondary'}
                    size="sm"
                    disabled={dirty}
                    {...(saved.active ? { className: 'lx-danger-text' } : {})}
                    onClick={() => {
                      offer.reset();
                      setAsked('offer');
                    }}
                  >
                    {saved.active ? (
                      <PauseCircle aria-hidden="true" />
                    ) : (
                      <PlayCircle aria-hidden="true" />
                    )}
                    {saved.active ? 'Stop offering this test' : 'Offer this test again'}
                  </Button>
                </div>
              ) : null}
            </section>
            <ChangeHistory id={saved.id} version={saved.version} />
          </>
        ) : null}
      </aside>
      {asked === 'price' && saved ? (
        <ConfirmDialog
          title="Change the price?"
          icon={IndianRupee}
          confirmLabel="Yes, change price"
          busy={save.isPending}
          message={
            <>
              <strong>{saved.test.name}</strong>: {formatRupees(saved.test.price)} →{' '}
              <strong>{formatRupees(Number(d.price))}</strong>
              <br />
              Reception bills the new price from now. Bills already made keep the old price.
            </>
          }
          onConfirm={() => {
            save.mutate();
          }}
          onCancel={() => {
            setAsked(null);
          }}
        />
      ) : null}
      {asked === 'offer' && saved ? (
        <ConfirmDialog
          title={
            saved.active ? `Stop offering ${saved.test.name}?` : `Offer ${saved.test.name} again?`
          }
          icon={saved.active ? PauseCircle : PlayCircle}
          tone={saved.active ? 'danger' : 'primary'}
          confirmLabel={saved.active ? 'Stop test' : 'Offer again'}
          reasonLabel="Reason"
          busy={offer.isPending}
          error={offer.error ? problem(offer.error) : undefined}
          message={
            saved.active
              ? 'It can no longer be billed. Tests already billed will still be finished, and old reports are not affected.'
              : 'Reception can bill it again immediately.'
          }
          onConfirm={(why) => {
            offer.mutate(why);
          }}
          onCancel={() => {
            setAsked(null);
          }}
        />
      ) : null}
    </div>
  );
}

/** Add, read or change one lab test (demo lab/master.js renderTestEditor). */
export function LabTestEditorPage() {
  const { id } = useParams();
  const { data: me } = useCurrentUser();
  const query = useQuery({
    queryKey: [...LAB_TESTS_KEY, id],
    queryFn: () => fetchLabTest(id ?? ''),
    enabled: id !== undefined,
    // Typed work must not be replaced under the reader's hands.
    refetchOnWindowFocus: false,
  });
  const edit = hasPermission(me, 'labtest.manage');
  if (!me) return <Spinner dark />;
  if (id === undefined) return <Editor key="new" saved={null} edit={edit} />;
  if (query.isError)
    return query.error instanceof ApiRequestError && query.error.status === 404 ? (
      <EmptyState
        icon={FlaskConical}
        title="Test not found"
        action={
          <Link className="btn btn-primary" to="/lab/tests">
            Back to the test list
          </Link>
        }
      />
    ) : (
      <Alert tone="danger">{problem(query.error)}</Alert>
    );
  if (!query.data) return <Spinner dark />;
  return <Editor key={`${id}-${String(query.data.version)}`} saved={query.data} edit={edit} />;
}
