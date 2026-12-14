import { useMutation, useQuery } from '@tanstack/react-query';
import { ArrowLeft, Printer } from 'lucide-react';
import { useEffect, useRef } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { formatDate, formatDateTime } from '@/shared/lib/format';
import { PrintFacts, PrintFooter, PrintHeader, PrintSheet } from '@/shared/print/PrintKit';
import { usePrintProfile } from '@/shared/print/printProfile';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchVisit, markPrinted, TYPE_LABEL, visitKey, VITAL_FIELDS } from '../api';

const GENDER: Record<string, string> = { M: 'Male', F: 'Female', O: 'Other' };

/**
 * The OP sheet the patient carries to the doctor; once the visit is completed the same page prints
 * the prescription. A second print says "Duplicate copy" (K05 §4).
 */
export function OpSheetPrintPage() {
  const { id = '' } = useParams();
  const [params] = useSearchParams();
  const { data: me } = useCurrentUser();
  const profile = usePrintProfile();
  const query = useQuery({
    queryKey: visitKey(id),
    queryFn: ({ signal }) => fetchVisit(id, signal),
  });
  const copy = useMutation({ mutationFn: () => markPrinted(Number(id)) });
  const printed = useRef(false);
  const ready = query.data !== undefined && profile.ready;

  const print = () => {
    copy.mutate(undefined, {
      onSuccess: () => {
        setTimeout(() => {
          window.print();
        }, 50);
      },
    });
  };

  useEffect(() => {
    if (ready && params.get('auto') === '1' && !printed.current) {
      printed.current = true;
      print();
    }
  });

  if (query.isError) return <Alert tone="danger">The visit could not be loaded. Try again.</Alert>;
  if (!query.data) return <Spinner dark />;
  const { visit: v, caseSheet: s } = query.data;
  const vitals = v.vitals ?? {};
  const isRx = s?.locked === true;
  return (
    <>
      <div className="row mb-2 no-print">
        <Button variant="primary" busy={copy.isPending} onClick={print}>
          <Printer aria-hidden="true" />
          Print
        </Button>
        <Link className="btn btn-secondary" to={`/op/visits/${id}`}>
          <ArrowLeft aria-hidden="true" />
          Open visit
        </Link>
      </div>
      <div className="pk-print">
        <PrintSheet>
          <PrintHeader
            title={isRx ? 'PRESCRIPTION' : 'OP SHEET'}
            unit="Outpatient Department"
            {...((copy.data?.copy ?? 1) > 1 ? { copy: 'DUPLICATE COPY' } : {})}
          />
          <PrintFacts
            left={[
              ['Patient Name', v.patientName],
              ['Patient ID', v.uhid],
              ['Gender | Age', `${GENDER[v.gender] ?? v.gender} | ${String(v.age)}`],
              ['Mobile', v.mobile],
              ['Allergies', v.allergies ?? 'None known'],
            ]}
            right={[
              ['Token', v.token],
              ['Doctor', v.doctorName],
              ['Department', `${v.departmentName}${v.room ? ` · Room ${v.room}` : ''}`],
              ['Visit', `${TYPE_LABEL[v.visitType]}${v.billNo ? ` · ${v.billNo}` : ''}`],
              ['Date', formatDateTime(v.createdAt)],
            ]}
          />
          <div className="pk-grp">
            <b>Vitals:</b>{' '}
            {VITAL_FIELDS.map(([k, label, unit]) => `${label} ${vitals[k] ?? '____'} ${unit}`).join(
              '   ',
            )}
            {vitals['bmi'] ? `   BMI ${vitals['bmi']}` : ''}
          </div>
          {isRx ? (
            <>
              <dl className="pk-kv">
                <div>
                  <dt>Complaints</dt>
                  <dd>{s.complaints ?? ''}</dd>
                </div>
                <div>
                  <dt>Diagnosis</dt>
                  <dd>{s.diagnosis ?? ''}</dd>
                </div>
              </dl>
              {s.prescription.length ? (
                <table className="pk-table">
                  <thead>
                    <tr>
                      <th>#</th>
                      <th>Medicine</th>
                      <th>Dose</th>
                      <th>Frequency</th>
                      <th>Days</th>
                      <th>Qty</th>
                      <th>Instructions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {s.prescription.map((l) => (
                      <tr key={l.lineNo}>
                        <td>{l.lineNo}</td>
                        <td>{l.itemName}</td>
                        <td>{l.dose}</td>
                        <td>{l.frequency}</td>
                        <td>{l.days}</td>
                        <td>{l.qty}</td>
                        <td>{l.instructions ?? ''}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              ) : null}
              {s.tests.length ? (
                <p className="pk-note">
                  <b>Investigations:</b> {s.tests.map((t) => t.name).join(', ')}
                </p>
              ) : null}
              {s.advice ? (
                <p className="pk-note">
                  <b>Advice:</b> {s.advice}
                </p>
              ) : null}
              {s.followUpDate ? (
                <p className="pk-note">
                  <b>Review on:</b> {formatDate(s.followUpDate)}
                </p>
              ) : null}
            </>
          ) : (
            <div className="pk-notes">
              <p>
                <b>Complaints / Findings / Diagnosis / Advice</b>
              </p>
            </div>
          )}
          <PrintFooter prepared={`Doctor: ${v.doctorName}`} printedBy={me?.fullName ?? ''} />
        </PrintSheet>
      </div>
    </>
  );
}
