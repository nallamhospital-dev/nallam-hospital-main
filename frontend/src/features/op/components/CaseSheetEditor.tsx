import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { BedDouble, CheckCircle2, FlaskConical, Pill, Save, Search, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { useUnsavedGuard } from '@/shared/hooks/useUnsavedGuard';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { errorText } from '@/shared/lib/errorText';
import { today } from '@/shared/lib/format';
import { wholeProblem } from '@/shared/lib/wholeNumber';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { LeaveDialog } from '@/shared/ui/LeaveDialog';
import { Modal } from '@/shared/ui/Modal';
import { QuantityInput } from '@/shared/ui/QuantityInput';
import {
  completeVisit,
  FREQUENCIES,
  OP_KEY,
  saveSheet,
  searchMedicines,
  searchTests,
  visitKey,
  type CaseSheet,
  type Option,
  type SheetInput,
} from '../api';

interface Rx {
  itemId: number;
  name: string;
  dose: string;
  frequency: string;
  /** As typed; the row says what is wrong with it. */
  days: string;
  instructions: string;
}

const TEXT_FIELDS = [
  ['complaints', 'Chief complaints', 2000],
  ['history', 'History', 2000],
  ['examination', 'Examination', 2000],
  ['diagnosis', 'Diagnosis', 1000],
  ['advice', 'Advice', 2000],
] as const;

const MAX_DAYS = 90;

type TextKey = (typeof TEXT_FIELDS)[number][0];

/**
 * The doctor's case sheet (demo op.js consult): notes, prescription and tests. Completing it locks
 * the sheet, sends the prescription to the pharmacy and the tests to the billing desk (K05 §6).
 */
export function CaseSheetEditor({
  visitId,
  sheet,
  doctorId,
}: {
  visitId: number;
  sheet: CaseSheet | null;
  doctorId: number | null;
}) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [text, setText] = useState<Record<TextKey, string>>(() => ({
    complaints: sheet?.complaints ?? '',
    history: sheet?.history ?? '',
    examination: sheet?.examination ?? '',
    diagnosis: sheet?.diagnosis ?? '',
    advice: sheet?.advice ?? '',
  }));
  const [followUp, setFollowUp] = useState(sheet?.followUpDate ?? '');
  const [rx, setRx] = useState<Rx[]>(
    () =>
      sheet?.prescription.map((l) => ({
        itemId: l.itemId,
        name: l.itemName,
        dose: l.dose,
        frequency: l.frequency,
        days: String(l.days),
        instructions: l.instructions ?? '',
      })) ?? [],
  );
  const [tests, setTests] = useState<{ id: number; name: string }[]>(
    () => sheet?.tests.map((t) => ({ id: t.tariffId, name: t.name })) ?? [],
  );
  const [admit, setAdmit] = useState<string | null>(null);

  const input = (): SheetInput => ({
    ...text,
    followUpDate: followUp || null,
    prescription: rx.map((r) => ({
      itemId: r.itemId,
      dose: r.dose,
      frequency: r.frequency,
      days: Number(r.days),
      instructions: r.instructions,
    })),
    tests: tests.map((t) => t.id),
  });
  const typed = JSON.stringify([text, followUp, rx, tests]);
  const [saved, setSaved] = useState(typed);
  const guard = useUnsavedGuard(typed !== saved);
  const badDate = followUp !== '' && followUp < today();
  const cannotSave = badDate || rx.some((r) => wholeProblem(r.days, 1, MAX_DAYS) !== null);
  const done = () => {
    void queryClient.invalidateQueries({ queryKey: OP_KEY });
    void queryClient.invalidateQueries({ queryKey: visitKey(visitId) });
  };
  const save = useMutation({
    mutationFn: async () => {
      const sent = typed;
      await saveSheet(visitId, input(), doctorId);
      return sent;
    },
    onSuccess: (sent) => {
      setSaved(sent);
      done();
      toast('Case sheet saved.', 'success');
    },
  });
  const finish = useMutation({
    mutationFn: (reason: string | null) =>
      completeVisit(
        visitId,
        reason === null ? input() : { ...input(), admitReason: reason },
        reason !== null,
        doctorId,
      ),
    onSuccess: (d) => {
      setAdmit(null);
      setSaved(typed);
      done();
      toast(
        d.caseSheet?.testBillNo
          ? `Visit completed. Tests sent to billing as ${d.caseSheet.testBillNo}.`
          : 'Visit completed.',
        'success',
      );
    },
  });
  const error = save.error ?? finish.error;

  return (
    <section className="card">
      <header className="card-head">
        <h2>Case sheet</h2>
      </header>
      <div className="card-body">
        {error ? (
          <Alert tone="danger">{errorText(error, 'Could not save the case sheet.')}</Alert>
        ) : null}
        <div className="cs-grid">
          {TEXT_FIELDS.map(([key, label, max]) => (
            <div className="field" key={key}>
              <label htmlFor={`cs-${key}`}>
                {label}
                {key === 'diagnosis' ? <span className="req"> *</span> : null}
              </label>
              <textarea
                id={`cs-${key}`}
                className="input"
                rows={3}
                maxLength={max}
                value={text[key]}
                onChange={(e) => {
                  setText((s) => ({ ...s, [key]: e.target.value }));
                }}
              />
            </div>
          ))}
          <div className="field">
            <label htmlFor="cs-follow">Follow-up date</label>
            <input
              id="cs-follow"
              className={badDate ? 'input is-invalid' : 'input'}
              type="date"
              min={today()}
              value={followUp}
              onChange={(e) => {
                setFollowUp(e.target.value);
              }}
            />
            {badDate ? (
              <div className="field-error">The follow-up date cannot be in the past.</div>
            ) : null}
          </div>
        </div>

        <div className="rx-head">
          <h3>
            <Pill className="ic-inline" aria-hidden="true" /> Prescription
          </h3>
          <span className="muted small">
            Quantity = doses a day × days; the pharmacy sees it at once.
          </span>
        </div>
        <Finder
          label="Add medicine"
          placeholder="Type a medicine name…"
          search={searchMedicines}
          onPick={(o) => {
            setRx((xs) =>
              xs.some((x) => x.itemId === o.id)
                ? xs
                : [
                    ...xs,
                    {
                      itemId: o.id,
                      name: o.name,
                      dose: '1 tab',
                      frequency: '1-0-1',
                      days: '5',
                      instructions: '',
                    },
                  ],
            );
          }}
        />
        {rx.length ? (
          <div className="table-scroll mt-1">
            <table className="table dense rx-table">
              <thead>
                <tr>
                  <th>Medicine</th>
                  <th>Dose</th>
                  <th>Frequency</th>
                  <th>Days</th>
                  <th>Instructions</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {rx.map((r, k) => {
                  const set = (patch: Partial<Rx>) => {
                    setRx((xs) => xs.map((x, j) => (j === k ? { ...x, ...patch } : x)));
                  };
                  return (
                    <tr key={r.itemId}>
                      <td className="strong">{r.name}</td>
                      <td>
                        <input
                          className="input input-sm"
                          aria-label={`Dose of ${r.name}`}
                          maxLength={30}
                          value={r.dose}
                          onChange={(e) => {
                            set({ dose: e.target.value });
                          }}
                        />
                      </td>
                      <td>
                        <select
                          className="input input-sm"
                          aria-label={`Frequency of ${r.name}`}
                          value={r.frequency}
                          onChange={(e) => {
                            set({ frequency: e.target.value });
                          }}
                        >
                          {FREQUENCIES.map((f) => (
                            <option key={f}>{f}</option>
                          ))}
                        </select>
                      </td>
                      <td>
                        <QuantityInput
                          label={`Days of ${r.name}`}
                          max={MAX_DAYS}
                          value={r.days}
                          onChange={(days) => {
                            set({ days });
                          }}
                        />
                      </td>
                      <td>
                        <input
                          className="input input-sm"
                          aria-label={`Instructions for ${r.name}`}
                          maxLength={100}
                          placeholder="After food"
                          value={r.instructions}
                          onChange={(e) => {
                            set({ instructions: e.target.value });
                          }}
                        />
                      </td>
                      <td className="ta-right">
                        <Button
                          variant="ghost"
                          size="sm"
                          aria-label={`Remove ${r.name}`}
                          onClick={() => {
                            setRx((xs) => xs.filter((_, j) => j !== k));
                          }}
                        >
                          <Trash2 aria-hidden="true" />
                        </Button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        ) : null}

        <div className="rx-head mt-2">
          <h3>
            <FlaskConical className="ic-inline" aria-hidden="true" /> Tests &amp; services
          </h3>
          <span className="muted small">Billed at the desk; done only after payment.</span>
        </div>
        <Finder
          label="Add test"
          placeholder="Type a test or service…"
          search={searchTests}
          onPick={(o) => {
            setTests((xs) =>
              xs.some((x) => x.id === o.id) ? xs : [...xs, { id: o.id, name: o.name }],
            );
          }}
        />
        {tests.length ? (
          <div className="dx-chips">
            {tests.map((t) => (
              <span className="dx inv" key={t.id}>
                {t.name}
                <button
                  type="button"
                  aria-label={`Remove ${t.name}`}
                  onClick={() => {
                    setTests((xs) => xs.filter((x) => x.id !== t.id));
                  }}
                >
                  ×
                </button>
              </span>
            ))}
          </div>
        ) : null}

        <div className="vh-actions mt-2">
          <Button
            busy={save.isPending}
            disabled={cannotSave}
            onClick={() => {
              save.mutate();
            }}
          >
            <Save aria-hidden="true" />
            Save draft
          </Button>
          <Button
            variant="primary"
            busy={finish.isPending && admit === null}
            disabled={cannotSave}
            onClick={() => {
              finish.mutate(null);
            }}
          >
            <CheckCircle2 aria-hidden="true" />
            Complete visit
          </Button>
          <Button
            variant="ghost"
            disabled={cannotSave}
            onClick={() => {
              setAdmit('');
            }}
          >
            <BedDouble aria-hidden="true" />
            Advise admission
          </Button>
        </div>
      </div>
      <LeaveDialog guard={guard} message="This case sheet has changes that are not saved." />
      {admit !== null ? (
        <Modal
          title="Advise admission"
          subtitle="The visit is completed and reception is told to admit the patient."
          onClose={() => {
            setAdmit(null);
          }}
          footer={
            <>
              <Button
                variant="ghost"
                onClick={() => {
                  setAdmit(null);
                }}
              >
                Cancel
              </Button>
              <Button
                variant="primary"
                busy={finish.isPending}
                disabled={!admit.trim()}
                onClick={() => {
                  finish.mutate(admit.trim());
                }}
              >
                Advise admission
              </Button>
            </>
          }
        >
          <div className="field">
            <label htmlFor="admit-reason">
              Reason <span className="req">*</span>
            </label>
            <input
              id="admit-reason"
              className="input"
              maxLength={200}
              value={admit}
              onChange={(e) => {
                setAdmit(e.target.value);
              }}
            />
          </div>
        </Modal>
      ) : null}
    </section>
  );
}

function Finder({
  label,
  placeholder,
  search,
  onPick,
}: {
  label: string;
  placeholder: string;
  search: (q: string, signal?: AbortSignal) => Promise<Option[]>;
  onPick: (o: Option) => void;
}) {
  const [q, setQ] = useState('');
  const needle = useDebouncedValue(q.trim(), 200);
  const found = useQuery({
    queryKey: [...OP_KEY, 'find', label, needle],
    queryFn: ({ signal }) => search(needle, signal),
    enabled: needle.length >= 2,
    staleTime: 60_000,
  });
  return (
    <div>
      <div className="search">
        <Search aria-hidden="true" />
        <input
          className="input"
          type="search"
          aria-label={label}
          placeholder={placeholder}
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
          }}
        />
      </div>
      {needle.length >= 2 && found.data?.length ? (
        <ul className="pick-list mt-1">
          {found.data.slice(0, 8).map((o) => (
            <li key={o.id}>
              <button
                type="button"
                className="btn btn-ghost btn-block"
                onClick={() => {
                  onPick(o);
                  setQ('');
                }}
              >
                <strong>{o.name}</strong>
                {o.hint ? <span className="muted small"> · {o.hint}</span> : null}
              </button>
            </li>
          ))}
        </ul>
      ) : null}
    </div>
  );
}
