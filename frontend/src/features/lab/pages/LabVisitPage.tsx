import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  ArrowLeft,
  BadgeCheck,
  Check,
  FileText,
  FlaskConical,
  Pencil,
  Phone,
  Save,
  Siren,
  X,
} from 'lucide-react';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { Button } from '@/shared/ui/Button';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Spinner } from '@/shared/ui/Spinner';
import { CriticalCallDialog } from '../components/CriticalCallDialog';
import { HandOverDialog } from '../components/HandOverDialog';
import { SendCard } from '../components/SendCard';
import { LAB_DESK_KEY } from '../desk';
import { amendReport, type HandOver, handOver, LAB_REPORTS_KEY } from '../reports';
import {
  FLAG_TEXT,
  type Flag,
  fetchResultVisit,
  LAB_RESULTS_KEY,
  liveFlag,
  logCall,
  type NewCall,
  OUTCOME_TEXT,
  receiveTube,
  rejectTube,
  type ResultTest,
  type ResultVisit,
  saveResults,
  setPregnancy,
  STATE_TEXT,
  verifyTest,
} from '../results';

function FlagText({ flag }: { flag: Flag }) {
  if (!flag) return <span className="h-flag ok">Normal</span>;
  const f = FLAG_TEXT[flag];
  return <span className={`h-flag ${f.cls}`}>{f.label}</span>;
}

const clock = (at: string) =>
  new Date(at).toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' });

/** Who the result waits for, in the demo's words, instead of a button that would fail. */
function waitText(t: ResultTest, v: ResultVisit): string {
  if (t.block === 'CALL_NEEDED') return 'Phone the doctor first';
  if (t.block === 'OWN_ENTRY') return 'Another doctor to sign';
  return v.verifiers.length
    ? `With ${v.verifiers.join(', ')}`
    : 'No signatory set up yet (User Management)';
}

const rowClass = (flag: Flag) =>
  flag === 'LL' || flag === 'HH'
    ? 'f-crit'
    : flag === 'H'
      ? 'f-hi'
      : flag === 'L'
        ? 'f-lo'
        : flag === 'A'
          ? 'f-abn'
          : '';

/**
 * The patient (SID) screen of the lab (demo lab/sid.js), slice L2b: receive or reject tubes and
 * enter every result of a test with live flags; a saved result changes only with a reason
 * (LR-24), and the range used is the one frozen at entry (LR-29).
 */
export function LabVisitPage() {
  const id = Number(useParams()['id']);
  const toast = useToast();
  const queryClient = useQueryClient();
  const user = useCurrentUser();
  const canWork = hasPermission(user.data, 'lab.work');
  const canDeliver = hasPermission(user.data, 'lab.deliver');
  const canCall = canWork || hasPermission(user.data, 'lab.verify');
  const [draft, setDraft] = useState<Record<number, Record<string, string>>>({});
  const [editing, setEditing] = useState<Set<number>>(new Set());
  const [correcting, setCorrecting] = useState<ResultTest | null>(null);
  const [calling, setCalling] = useState<ResultTest | null>(null);
  const [signing, setSigning] = useState<ResultTest | null>(null);
  const [handing, setHanding] = useState(false);
  const [rejecting, setRejecting] = useState<string | null>(null);
  const key = [...LAB_RESULTS_KEY, 'visit', id];
  const visit = useQuery({
    queryKey: key,
    queryFn: ({ signal }) => fetchResultVisit(id, signal),
    enabled: Number.isFinite(id),
  });
  const done = (v: ResultVisit, message: string) => {
    queryClient.setQueryData(key, v);
    void queryClient.invalidateQueries({ queryKey: LAB_DESK_KEY });
    void queryClient.invalidateQueries({ queryKey: [...LAB_REPORTS_KEY, 'desk'] });
    toast(message, 'success');
  };
  const receive = useMutation({
    mutationFn: receiveTube,
    onSuccess: (v, code) => {
      done(v, `${code} received in the lab.`);
    },
    onError: (e) => {
      toast(errorText(e, 'Could not receive the tube.'), 'error');
    },
  });
  const reject = useMutation({
    mutationFn: ({ code, reason }: { code: string; reason: string }) => rejectTube(code, reason),
    onSuccess: (v) => {
      setRejecting(null);
      done(v, 'Sample rejected — recollection requested.');
    },
    onError: (e) => {
      toast(errorText(e, 'Could not reject the sample.'), 'error');
    },
  });
  const save = useMutation({
    mutationFn: ({ t, reason }: { t: ResultTest; reason?: string }) =>
      t.verifiedAt
        ? amendReport(t.orderItemId, {
            version: t.version,
            values: valuesOf(t),
            reason: reason ?? '',
          })
        : saveResults(t.orderItemId, {
            version: t.version,
            values: valuesOf(t),
            ...(reason ? { reason } : {}),
          }),
    onSuccess: (v, { t }) => {
      setCorrecting(null);
      setEditing((s) => {
        const n = new Set(s);
        n.delete(t.orderItemId);
        return n;
      });
      setDraft((d) =>
        Object.fromEntries(Object.entries(d).filter(([k]) => Number(k) !== t.orderItemId)),
      );
      done(v, t.verifiedAt ? `${t.name}: report amended.` : `${t.name}: results saved.`);
    },
    onError: (e) => {
      toast(errorText(e, 'Could not save the results.'), 'error');
    },
  });
  const call = useMutation({
    mutationFn: ({ t, body }: { t: ResultTest; body: NewCall }) => logCall(t.orderItemId, body),
    onSuccess: (v) => {
      setCalling(null);
      done(v, 'Call logged.');
    },
    onError: (e) => {
      toast(errorText(e, 'Could not log the call.'), 'error');
    },
  });
  const verify = useMutation({
    mutationFn: (t: ResultTest) => verifyTest(t.orderItemId, t.version),
    onSuccess: (v, t) => {
      setSigning(null);
      done(v, `${t.name} verified and released.`);
    },
    onError: (e) => {
      setSigning(null);
      toast(errorText(e, 'Could not verify the result.'), 'error');
      void queryClient.invalidateQueries({ queryKey: key });
    },
  });
  const hand = useMutation({
    mutationFn: (h: HandOver) => handOver(id, h),
    onSuccess: (v) => {
      setHanding(false);
      done(v, 'Report handed over.');
    },
    onError: (e) => {
      toast(errorText(e, 'Could not hand over the report.'), 'error');
    },
  });
  const pregnancy = useMutation({
    mutationFn: (p: boolean | null) => setPregnancy(id, p),
    onSuccess: (v) => {
      done(v, 'Pregnancy updated; normal ranges chosen again.');
    },
    onError: (e) => {
      toast(errorText(e, 'Could not change pregnancy.'), 'error');
    },
  });

  const valuesOf = (t: ResultTest) =>
    Object.fromEntries(
      t.rows.map((r) => [r.name, draft[t.orderItemId]?.[r.name] ?? r.value ?? '']),
    );

  if (visit.isError) return <EmptyState icon={FlaskConical} title="Lab visit not found" />;
  const v = visit.data;
  if (!v) return <Spinner dark />;
  const allDone = v.tests.every((t) => t.status === 'COMPLETED' || t.status === 'CANCELLED');
  const handedAt = v.handedOverAt;
  const staleCopy =
    handedAt !== null && v.tests.some((t) => t.amendments.some((a) => a.at > handedAt));
  const tubes = [...new Map(v.tests.map((t) => [t.tubeCode, t])).values()];
  return (
    <div className="h-lab h-ptview">
      <div className="h-ptnav">
        <Link className="btn btn-secondary" to="/lab">
          <ArrowLeft size={15} aria-hidden />
          Worklist
        </Link>
      </div>
      <div className="h-banner">
        <div className="h-bn-name">
          <b>{v.patientName}</b>
          <small>
            {[v.ageText, v.gender].filter(Boolean).join(' / ')} ·{' '}
            <span className="mono">{v.uhid}</span>
          </small>
        </div>
        <div>
          <label>SID</label>
          <span className="mono">{v.sid}</span>
        </div>
        {v.gender === 'F' ? (
          <div>
            <label htmlFor="lab-preg">Pregnant?</label>
            <select
              id="lab-preg"
              className="input input-sm"
              disabled={!canWork || pregnancy.isPending}
              value={v.pregnant === null ? '' : v.pregnant ? 'Y' : 'N'}
              onChange={(e) => {
                pregnancy.mutate(e.target.value === '' ? null : e.target.value === 'Y');
              }}
            >
              <option value="">Not known</option>
              <option value="Y">Yes</option>
              <option value="N">No</option>
            </select>
          </div>
        ) : null}
        {v.tests.some((t) => t.critical) ? (
          <div className="h-bn-flags">
            <span className="h-alert red">
              <Siren size={14} aria-hidden />
              Critical value
            </span>
          </div>
        ) : null}
      </div>

      <section className="h-box">
        <div className="h-sech">
          <h2>Sample tubes</h2>
        </div>
        <table className="h-table">
          <tbody>
            {tubes.map((t) => (
              <tr key={t.tubeCode}>
                <td className="mono">{t.tubeCode}</td>
                <td>
                  {v.tests
                    .filter((x) => x.tubeCode === t.tubeCode)
                    .map((x) => x.code ?? x.name)
                    .join(', ')}
                </td>
                <td>{!t.collected ? 'Not collected' : t.received ? 'In the lab' : 'On the way'}</td>
                <td className="ta-right h-acts">
                  {canWork && t.collected && !t.received ? (
                    <Button
                      size="sm"
                      variant="primary"
                      disabled={receive.isPending}
                      onClick={() => {
                        receive.mutate(t.tubeCode);
                      }}
                    >
                      <Check size={14} aria-hidden />
                      Receive
                    </Button>
                  ) : null}
                  {canWork &&
                  t.collected &&
                  !v.tests.some((x) => x.tubeCode === t.tubeCode && x.verifiedAt) ? (
                    <Button
                      size="sm"
                      onClick={() => {
                        setRejecting(t.tubeCode);
                      }}
                    >
                      <X size={14} aria-hidden />
                      Reject
                    </Button>
                  ) : null}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>

      <section className="h-box">
        <div className="h-sech">
          <h2>Results</h2>
        </div>
        <table className="h-table h-res">
          <thead>
            <tr>
              <th>Parameter</th>
              <th>Result</th>
              <th>Unit</th>
              <th>Flag</th>
              <th>Normal range</th>
              <th>Previous</th>
            </tr>
          </thead>
          <tbody>
            {v.tests.map((t) => {
              const open =
                t.received &&
                ((canWork &&
                  (t.status === 'SAMPLE_COLLECTED' ||
                    (t.status === 'RESULTED' && editing.has(t.orderItemId)))) ||
                  (v.canAmend && t.status === 'COMPLETED' && editing.has(t.orderItemId)));
              const state = STATE_TEXT[t.status];
              return [
                <tr className="g" key={`g${t.orderItemId}`}>
                  <td colSpan={6}>
                    <div className="h-grp">
                      <b>{t.name}</b>
                      <span className="h-muted mono">{t.tubeCode}</span>
                      <span className={`h-state ${state.tone}`}>
                        {t.received || t.status !== 'SAMPLE_COLLECTED'
                          ? state.label
                          : 'On the way to the lab'}
                      </span>
                      <span className="h-grow" />
                      {open ? (
                        <Button
                          size="sm"
                          variant="primary"
                          disabled={save.isPending}
                          onClick={() => {
                            if (t.status !== 'SAMPLE_COLLECTED') setCorrecting(t);
                            else save.mutate({ t });
                          }}
                        >
                          <Save size={14} aria-hidden />
                          {t.verifiedAt ? 'Save amendment' : 'Save results'}
                        </Button>
                      ) : (canWork && t.status === 'RESULTED') ||
                        (v.canAmend && t.status === 'COMPLETED' && !t.hidden) ? (
                        <Button
                          size="sm"
                          onClick={() => {
                            setEditing((s) => new Set(s).add(t.orderItemId));
                          }}
                        >
                          <Pencil size={14} aria-hidden />
                          {t.verifiedAt ? 'Amend' : 'Correct'}
                        </Button>
                      ) : null}
                      {t.callNeeded && canCall ? (
                        <Button
                          size="sm"
                          variant="danger"
                          onClick={() => {
                            setCalling(t);
                          }}
                        >
                          <Phone size={14} aria-hidden />
                          Log call
                        </Button>
                      ) : null}
                      {t.status === 'RESULTED' && !open ? (
                        t.block === 'NONE' ? (
                          <Button
                            size="sm"
                            variant="primary"
                            onClick={() => {
                              setSigning(t);
                            }}
                          >
                            <BadgeCheck size={14} aria-hidden />
                            Verify
                          </Button>
                        ) : (
                          <span className="h-wait">{waitText(t, v)}</span>
                        )
                      ) : null}
                    </div>
                    {t.reportNo ? (
                      <div className="h-line">
                        Report <span className="mono">{t.reportNo}</span>
                        {t.signer ? ` · signed by ${t.signer}` : ''}
                      </div>
                    ) : null}
                    {t.calls.map((c) => (
                      <div className="h-line" key={c.at}>
                        {OUTCOME_TEXT[c.outcome]}: {c.toName} at {clock(c.at)} — {c.values}
                        {c.readBack ? ' (read back)' : ''}
                      </div>
                    ))}
                    {t.amendments.map((a) => (
                      <div className="h-line" key={a.no}>
                        Amended by {a.by ?? 'staff'}: {a.changes}. {a.reason}{' '}
                        <Link to={`/lab/visits/${v.id}/report?asOf=${encodeURIComponent(a.at)}`}>
                          View the report as it was before
                        </Link>
                      </div>
                    ))}
                    {t.corrections.map((c) => (
                      <div className="h-line" key={`${c.at}${c.name}`}>
                        {c.name} changed {c.from} → {c.to} by {c.by ?? 'staff'}: {c.reason}
                      </div>
                    ))}
                  </td>
                </tr>,
                ...(t.hidden
                  ? [
                      <tr key={`h${t.orderItemId}`}>
                        <td colSpan={6} className="h-note">
                          Confidential test — the result is visible to lab staff only.
                        </td>
                      </tr>,
                    ]
                  : []),
                ...t.rows.map((r) => {
                  const value = draft[t.orderItemId]?.[r.name] ?? r.value ?? '';
                  const flag = open ? liveFlag(r, value) : r.flag;
                  const changed = t.corrections.some((c) => c.name === r.name);
                  return (
                    <tr className={rowClass(flag)} key={`${t.orderItemId}-${r.name}`}>
                      <td>{r.name}</td>
                      <td>
                        {open ? (
                          <input
                            className="h-in"
                            aria-label={`${t.name} ${r.name}`}
                            value={value}
                            onChange={(e) => {
                              setDraft((d) => ({
                                ...d,
                                [t.orderItemId]: {
                                  ...d[t.orderItemId],
                                  [r.name]: e.target.value,
                                },
                              }));
                            }}
                          />
                        ) : (
                          <span className="h-val">
                            {r.value ?? '—'}
                            {changed ? <small className="h-muted"> changed</small> : null}
                          </span>
                        )}
                      </td>
                      <td>{r.unit}</td>
                      <td>{value ? <FlagText flag={flag} /> : null}</td>
                      <td>{r.range}</td>
                      <td className="h-prev">{r.previous ?? '—'}</td>
                    </tr>
                  );
                }),
              ];
            })}
          </tbody>
        </table>
      </section>

      {v.tests.some((t) => t.verifiedAt) ? (
        <section className="h-box">
          <div className="h-sech">
            <h2>Report</h2>
            <span className="h-muted">
              {v.handedOverAt
                ? staleCopy
                  ? `${v.handedToName ?? 'The patient'} has the old copy — hand over the amended report`
                  : `Handed over to ${v.handedToName ?? 'the patient'}`
                : allDone
                  ? 'Ready'
                  : 'Partial — some tests are still waiting'}
            </span>
            <span className="h-grow" />
            <Link className="btn btn-secondary" to={`/lab/visits/${v.id}/report`}>
              <FileText size={15} aria-hidden />
              View / print
            </Link>
            {canDeliver && allDone && (!v.handedOverAt || staleCopy) ? (
              <Button
                variant="primary"
                onClick={() => {
                  setHanding(true);
                }}
              >
                Hand over
              </Button>
            ) : null}
          </div>
        </section>
      ) : null}
      {canDeliver ? (
        <SendCard
          visit={v}
          ready={allDone && v.tests.some((t) => t.verifiedAt)}
          onSent={(now, opened) => {
            done(
              now,
              opened
                ? 'Message opened in WhatsApp. Press Send there.'
                : 'Message ready. Open it with the link under Messages.',
            );
          }}
        />
      ) : null}
      {handing ? (
        <HandOverDialog
          patientName={v.patientName}
          confidential={v.confidential}
          busy={hand.isPending}
          onSave={(h) => {
            hand.mutate(h);
          }}
          onClose={() => {
            setHanding(false);
          }}
        />
      ) : null}
      {calling ? (
        <CriticalCallDialog
          test={calling}
          busy={call.isPending}
          onSave={(body) => {
            call.mutate({ t: calling, body });
          }}
          onClose={() => {
            setCalling(null);
          }}
        />
      ) : null}
      {signing ? (
        <ConfirmDialog
          title={`Verify ${signing.name}?`}
          message={
            v.signAs
              ? `The report is released and signed as ${v.signAs}. After this it changes only by an amendment.`
              : 'The report is released in your name. After this it changes only by an amendment.'
          }
          confirmLabel="Verify & release"
          busy={verify.isPending}
          onConfirm={() => {
            verify.mutate(signing);
          }}
          onCancel={() => {
            setSigning(null);
          }}
        />
      ) : null}
      {correcting ? (
        <ConfirmDialog
          title={`${correcting.verifiedAt ? 'Amend' : 'Correct'} ${correcting.name}?`}
          message={
            correcting.verifiedAt
              ? 'The report is marked AMENDED. The old version stays on record; give everyone who has it the new copy.'
              : 'The old values are kept with your reason in the correction history.'
          }
          confirmLabel={correcting.verifiedAt ? 'Save amendment' : 'Save correction'}
          reasonLabel={
            correcting.verifiedAt
              ? 'Why are you amending the report?'
              : 'Why are you correcting the result?'
          }
          busy={save.isPending}
          onConfirm={(reason) => {
            save.mutate({ t: correcting, reason });
          }}
          onCancel={() => {
            setCorrecting(null);
          }}
        />
      ) : null}
      {rejecting ? (
        <ConfirmDialog
          title={`Reject tube ${rejecting}?`}
          message="The patient (or the ward) is asked for a fresh sample. Results already entered for this tube are cleared."
          confirmLabel="Reject & ask for new sample"
          tone="danger"
          reasonLabel="Why is the sample rejected? (haemolysed, clotted, not enough, wrong tube, no label)"
          busy={reject.isPending}
          onConfirm={(reason) => {
            reject.mutate({ code: rejecting, reason });
          }}
          onCancel={() => {
            setRejecting(null);
          }}
        />
      ) : null}
    </div>
  );
}
