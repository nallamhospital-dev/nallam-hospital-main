import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, FileText, Printer } from 'lucide-react';
import { useState } from 'react';
import { flushSync } from 'react-dom';
import { Link, useParams } from 'react-router';
import { Barcode } from '@/shared/ui/Barcode';
import { EmptyState } from '@/shared/ui/EmptyState';
import { DocMeta, Letterhead, SignBlock } from '@/shared/ui/Letterhead';
import { Spinner } from '@/shared/ui/Spinner';
import { CONTAINER } from '../api';
import { fetchDeskVisit, LAB_DESK_KEY, TYPE_LONG } from '../desk';

const day = (at: string) => new Date(at).toLocaleDateString('en-IN');
const dayTime = (at: string) =>
  new Date(at).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' });

/**
 * Tube labels 50 × 25 mm and the A4 lab request sheet (demo labdesk.js renderLabels). Labels are
 * stuck on the tubes in front of the patient (K11 §6).
 */
export function LabLabelsPage() {
  const id = Number(useParams()['id']);
  const [printing, setPrinting] = useState<'labels' | 'sheet' | null>(null);
  const visit = useQuery({
    queryKey: [...LAB_DESK_KEY, 'visit', id],
    queryFn: ({ signal }) => fetchDeskVisit(id, signal),
    enabled: Number.isFinite(id),
  });
  const print = (part: 'labels' | 'sheet') => {
    flushSync(() => {
      setPrinting(part);
    });
    window.print();
    setPrinting(null);
  };

  if (visit.isError) return <EmptyState icon={FileText} title="Visit not found" />;
  const v = visit.data;
  if (!v) return <Spinner dark />;
  const p = v.patient;
  return (
    <div>
      <div className="lbl-bar no-print">
        <Link className="btn btn-ghost btn-sm" to="/lab">
          <ArrowLeft size={14} aria-hidden />
          Back to the worklist
        </Link>
        <div className="lbl-bar-acts">
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => {
              print('labels');
            }}
          >
            <Printer size={15} aria-hidden />
            Print tube labels ({v.tubes.length})
          </button>
          <button
            type="button"
            className="btn btn-secondary"
            onClick={() => {
              print('sheet');
            }}
          >
            <FileText size={15} aria-hidden />
            Print request sheet
          </button>
        </div>
      </div>

      <section className={`lbl-section ${printing === 'sheet' ? 'no-print' : ''}`}>
        <div className="lbl-sec-head no-print">
          <div>
            <strong>Tube barcode labels</strong>
            <span className="muted small"> 50 × 25 mm stickers for the barcode label printer</span>
          </div>
        </div>
        <div className="card lbl-card">
          <div className="label-sheet">
            {v.tubes.map((t) => (
              <div className="tube-label" key={t.code}>
                <div className="tl-top">
                  <strong>{p.name.slice(0, 22)}</strong>
                  <span>{[p.ageText, p.gender].filter(Boolean).join(' ')}</span>
                </div>
                <Barcode text={t.code} height={28} />
                <div className="tl-code mono">{t.code}</div>
                <div className="tl-bot">
                  <span>{t.testCodes.join(' · ')}</span>
                  <span className="tl-c">{t.container}</span>
                </div>
                <div className="tl-bot">
                  <span>{p.uhid}</span>
                  <span>
                    {day(v.createdAt)}
                    {v.priority !== 'ROUTINE' ? ` · ${v.priority}` : ''}
                  </span>
                </div>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className={`lbl-section ${printing === 'labels' ? 'no-print' : ''}`}>
        <div className="lbl-sec-head no-print">
          <div>
            <strong>Lab request sheet</strong>
            <span className="muted small"> A4 portrait for the bench file</span>
          </div>
        </div>
        <article className="doc">
          <Letterhead title="LAB REQUEST SHEET" sub={TYPE_LONG[v.type]} code={v.sid} />
          <DocMeta
            pairs={[
              ['Patient', p.name],
              ['Patient ID', <span className="mono">{p.uhid}</span>],
              ['Age / Sex', [p.ageText, p.gender].filter(Boolean).join(' / ')],
              ['Doctor', v.doctor ?? 'Self'],
              ['Priority', v.priority],
              ['Requested', dayTime(v.createdAt)],
              ['Token', v.point === 'CASUALTY' ? 'Casualty' : v.token],
            ]}
          />
          <table className="rc-table">
            <thead>
              <tr>
                <th>Tube</th>
                <th>Container</th>
                <th>Tests</th>
                <th>Collected time</th>
              </tr>
            </thead>
            <tbody>
              {v.tubes.map((t) => (
                <tr key={t.code}>
                  <td className="mono">{t.code}</td>
                  <td>{CONTAINER[t.container].name}</td>
                  <td>
                    {t.tests.map((n) => (
                      <div key={n}>{n}</div>
                    ))}
                  </td>
                  <td>{t.collectedAt ? dayTime(t.collectedAt) : ''}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {v.clinicalNotes ? (
            <p className="mt-2">
              <strong>Clinical notes:</strong> {v.clinicalNotes}
            </p>
          ) : null}
          <SignBlock
            people={[
              ['Collected by', ''],
              ['Received in lab', ''],
            ]}
          />
        </article>
      </section>
    </div>
  );
}
