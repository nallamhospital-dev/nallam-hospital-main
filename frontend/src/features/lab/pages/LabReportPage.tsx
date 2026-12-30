import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, FileText, Hourglass, Lock, Printer } from 'lucide-react';
import { Link, useParams, useSearchParams } from 'react-router';
import { useToast } from '@/shared/hooks/useToast';
import { ApiRequestError } from '@/shared/api/http';
import { errorText } from '@/shared/lib/errorText';
import { formatDateTime } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { DocMeta, Letterhead } from '@/shared/ui/Letterhead';
import { Spinner } from '@/shared/ui/Spinner';
import {
  fetchReport,
  LAB_REPORTS_KEY,
  type LabReport,
  markPrinted,
  type ReportTest,
  signatureUrl,
} from '../reports';

const CAME = { DOCTOR: 'OP', OUTSIDE: 'Outside doctor', SELF: 'Self request' } as const;
const at = (t: string | null) => (t ? formatDateTime(t) : '—');

/**
 * The combined report of one SID (demo labdesk.js renderVisitReport). Opening it is recorded, so
 * it is read once and not again in the background. ?asOf= shows the version an amendment replaced.
 */
export function LabReportPage() {
  const { id = '' } = useParams();
  const [params] = useSearchParams();
  const asOf = params.get('asOf');
  const toast = useToast();
  const queryClient = useQueryClient();
  const key = [...LAB_REPORTS_KEY, 'visit', id, asOf];
  const report = useQuery({
    queryKey: key,
    queryFn: ({ signal }) => fetchReport(id, asOf, signal),
    staleTime: Infinity,
    gcTime: 0,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });
  const print = useMutation({
    mutationFn: (visitId: number) => markPrinted(visitId),
    onSuccess: () => {
      window.print();
      queryClient.setQueryData<LabReport>(key, (r) => (r ? { ...r, copies: r.copies + 1 } : r));
    },
    onError: (e) => {
      toast(errorText(e, 'Could not record the print. Try again.'), 'error');
    },
  });

  if (report.isError) {
    return report.error instanceof ApiRequestError && report.error.status === 404 ? (
      <EmptyState icon={Hourglass} title="No verified results yet">
        The report is available after verification.
      </EmptyState>
    ) : (
      <Alert tone="danger">The report could not be loaded. Try again.</Alert>
    );
  }
  const r = report.data;
  if (!r) return <Spinner dark />;
  if (r.locked) {
    return (
      <EmptyState icon={Lock} title="Confidential report">
        Only lab staff can open it. The patient collects it in person at the lab.
      </EmptyState>
    );
  }
  const amended = r.tests.some((t) => t.amendments.length > 0);
  const title = `LABORATORY REPORT${r.pending.length ? ' (PARTIAL)' : ''}${amended && !r.superseded ? ' — AMENDED' : ''}`;
  const departments = [...new Set(r.tests.map((t) => t.department).filter(Boolean))].join(' · ');
  return (
    <>
      <div className="row mb-2 no-print">
        {r.superseded ? (
          <Link className="btn btn-primary" to={`/lab/visits/${r.visitId}/report`}>
            <FileText size={15} aria-hidden />
            Open the current report
          </Link>
        ) : (
          <Button
            variant="primary"
            busy={print.isPending}
            onClick={() => {
              print.mutate(r.visitId);
            }}
          >
            <Printer size={15} aria-hidden />
            Print / Save PDF
          </Button>
        )}
        <Link className="btn btn-ghost" to={`/lab/visits/${r.visitId}`}>
          <ArrowLeft size={15} aria-hidden />
          SID {r.sid}
        </Link>
      </div>
      <article className={`doc lab-report ${r.superseded ? 'rep-superseded' : ''}`}>
        <Letterhead title={title} sub={departments} code={r.sid} />
        {r.establishmentRegNo ? (
          <p className="rep-reg">Clinical Establishment Reg. No. {r.establishmentRegNo}</p>
        ) : null}
        {r.superseded ? (
          <p className="rep-stamp">
            SUPERSEDED — this version was replaced by an amended report. Not valid for clinical use.
          </p>
        ) : r.copies ? (
          <p className="rep-copy">
            Duplicate copy — printed {r.copies} time{r.copies > 1 ? 's' : ''} before
          </p>
        ) : null}
        <DocMeta
          pairs={[
            ['Patient', r.patientName],
            ['Patient ID', <span className="mono">{r.uhid}</span>],
            [
              'Age / Sex',
              `${[r.ageText, r.gender].filter(Boolean).join(' / ')}${r.pregnant ? ' · Pregnant' : ''}`,
            ],
            ['Referred by', r.doctor ?? (r.cameBy === 'SELF' ? 'Self' : '—')],
            ['SID', <span className="mono">{r.sid}</span>],
            ['Collected', at(r.collectedAt)],
            ['Received', at(r.receivedAt)],
            ['Reported', at(r.reportedAt)],
            ['Patient type', r.cameBy ? CAME[r.cameBy] : '—'],
          ]}
        />
        {r.tests.map((t) => (
          <TestSection key={t.orderItemId} t={t} />
        ))}
        {r.pending.length ? (
          <p className="rep-pending">
            Pending: {r.pending.join(', ')} — will follow in a separate report.
          </p>
        ) : null}
        <p className="rc-small mt-2">
          H = above range · L = below range · HH / LL = critical · * = abnormal finding. Results
          relate only to the sample received. Please correlate clinically.
          {r.confidential ? ' Confidential — handed to the patient in person.' : ''}
        </p>
        <Signatures tests={r.tests} />
        <p className="rc-thanks">— End of report —</p>
      </article>
    </>
  );
}

function TestSection({ t }: { t: ReportTest }) {
  return (
    <section>
      <h3 className="doc-h">
        {t.name}{' '}
        <small className="muted">
          {[t.sampleType, t.method ? `Method: ${t.method}` : null, t.reportNo]
            .filter(Boolean)
            .map((x) => `· ${x}`)
            .join(' ')}
          {t.amendments.length ? ' · AMENDED' : ''}
        </small>
      </h3>
      <table className="rc-table lab-rep">
        <thead>
          <tr>
            <th>Investigation</th>
            <th>Result</th>
            <th>Unit</th>
            <th>Biological reference interval</th>
          </tr>
        </thead>
        <tbody>
          {t.rows.map((x) => (
            <tr key={x.name} className={x.flag ? 'abn' : ''}>
              <td>{x.name}</td>
              <td>
                <strong>{x.value ?? '—'}</strong>
                {x.flag ? (
                  <span className="rep-flag">
                    {' '}
                    {x.flag === 'A' ? '*' : x.flag}
                    {x.flag.length === 2 ? ' (critical)' : ''}
                  </span>
                ) : null}
                {x.amended ? <span className="rep-flag"> amended</span> : null}
              </td>
              <td>{x.unit}</td>
              <td>{x.range}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {t.note ? <p className="rc-small">Note: {t.note}</p> : null}
      {t.calls.map((c) => (
        <p className="rep-call" key={c.at}>
          Critical value informed to {c.toName} at {at(c.at)} by {c.by ?? 'staff'} (read back).
        </p>
      ))}
      {t.amendments.map((a) => (
        <p className="rep-amend" key={a.no}>
          <b>Amended {at(a.at)}</b> by {a.by ?? 'staff'}. Reason: {a.reason}. Changed:{' '}
          {a.changes.map((c) => `${c.name} ${c.from} → ${c.to}`).join(', ')}. This report replaces
          the one released on {at(a.replaced)}.
        </p>
      ))}
    </section>
  );
}

/** Who tested and who signed, each once, even when they share several tests. */
function Signatures({ tests }: { tests: ReportTest[] }) {
  const testers = [...new Set(tests.map((t) => t.testedBy).filter((x) => x !== null))];
  const signers = [...new Map(tests.filter((t) => t.signer).map((t) => [t.signer, t])).values()];
  return (
    <div className="doc-signs lab-signs">
      {testers.map((name) => (
        <div key={name}>
          <div className="sig-img" />
          <div className="sig-line" />
          <strong>{name}</strong>
          <span>Tested by</span>
        </div>
      ))}
      {signers.map((t) => {
        const [name, ...rest] = (t.signer ?? '').split(' — ');
        return (
          <div key={t.signer}>
            {t.signature ? (
              <img className="sig-img" src={signatureUrl(t.orderItemId)} alt="" />
            ) : (
              <div className="sig-img" />
            )}
            <div className="sig-line" />
            <strong>{name}</strong>
            <span>{rest.join(' — ')}</span>
            <span>Verified &amp; signed {at(t.signedAt)}</span>
          </div>
        );
      })}
    </div>
  );
}
