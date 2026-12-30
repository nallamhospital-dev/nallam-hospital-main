import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, CheckCircle2, Download } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { formatDateTime } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { downloadCsv } from '../csv';
import {
  fetchRegister,
  LAB_REGISTER_KEY,
  markReported,
  type NotifiableCase,
  PORTAL,
} from '../reports';

const statusText = (c: NotifiableCase) =>
  c.status === 'REPORTED' ? 'Reported' : c.overdue ? 'Overdue' : 'To report';

/** Notification Register (demo lab/notifiable.js, LR-27): positive notifiable results. */
export function NotifiablePage() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [tab, setTab] = useState<'PENDING' | 'REPORTED'>('PENDING');
  const [marking, setMarking] = useState<NotifiableCase | null>(null);
  const register = useQuery({
    queryKey: LAB_REGISTER_KEY,
    queryFn: ({ signal }) => fetchRegister(signal),
  });
  const mark = useMutation({
    mutationFn: ({ c, ref, note }: { c: NotifiableCase; ref: string; note: string }) =>
      markReported(c.orderItemId, { portalRef: ref, note }),
    onSuccess: (list) => {
      queryClient.setQueryData(LAB_REGISTER_KEY, list);
      setMarking(null);
      toast('Recorded as reported.', 'success');
    },
    onError: (e) => {
      toast(errorText(e, 'Could not save the portal ID.'), 'error');
    },
  });
  if (register.isError)
    return <Alert tone="danger">The register could not be loaded. Try again.</Alert>;
  if (!register.data) return <Spinner dark />;
  const all = register.data;
  const rows = all.filter((c) => c.status === tab);
  return (
    <>
      <PageHeader
        subtitle="Positive results of notifiable diseases. Report each one on the government portal in time and record its ID here."
        actions={
          <Button
            disabled={!all.length}
            onClick={() => {
              downloadCsv('notification-register.csv', [
                [
                  'Positive on',
                  'Patient',
                  'Patient ID',
                  'Sex',
                  'Mobile',
                  'Test',
                  'Result',
                  'Report to',
                  'Status',
                  'Portal ID',
                  'Reported by',
                  'Reported at',
                ],
                ...all.map((c) => [
                  formatDateTime(c.positiveAt),
                  c.patientName,
                  c.uhid,
                  c.gender,
                  c.mobile,
                  c.test,
                  c.result,
                  PORTAL[c.program],
                  statusText(c),
                  c.portalRef,
                  c.reportedBy,
                  c.reportedAt ? formatDateTime(c.reportedAt) : '',
                ]),
              ]);
            }}
          >
            <Download size={15} aria-hidden />
            Export CSV
          </Button>
        }
      />
      <div className="h-box">
        <nav className="h-tabs" aria-label="Register">
          {(['PENDING', 'REPORTED'] as const).map((t) => (
            <button
              type="button"
              key={t}
              className={`h-tab ${t === tab ? 'on' : ''}`}
              onClick={() => {
                setTab(t);
              }}
            >
              {t === 'PENDING' ? 'To report' : 'Reported'}
              <span className="h-c">{all.filter((c) => c.status === t).length}</span>
            </button>
          ))}
        </nav>
        <div className="h-tablewrap">
          <table className="h-table">
            <thead>
              <tr>
                <th>Positive on</th>
                <th>Patient</th>
                <th>Test · result</th>
                <th>Report to</th>
                <th>Status</th>
                <th aria-label="Action" />
              </tr>
            </thead>
            <tbody>
              {rows.map((c) => (
                <tr key={c.orderItemId}>
                  <td>{formatDateTime(c.positiveAt)}</td>
                  <td className="h-pt">
                    <b>{c.patientName}</b>
                    <small>{[c.uhid, c.gender, c.mobile].filter(Boolean).join(' · ')}</small>
                  </td>
                  <td>
                    {c.test}
                    <div className="h-line">
                      {c.result} · <Link to={`/lab/visits/${c.visitId}`}>SID {c.sid}</Link>
                    </div>
                  </td>
                  <td>{PORTAL[c.program]}</td>
                  <td>
                    <span className={c.overdue ? 'h-warn' : ''}>{statusText(c)}</span>
                    <div className="h-line">
                      {c.status === 'REPORTED'
                        ? `ID ${c.portalRef ?? ''} · ${c.reportedBy ?? ''} · ${c.reportedAt ? formatDateTime(c.reportedAt) : ''}`
                        : `By ${formatDateTime(c.dueAt)}`}
                    </div>
                  </td>
                  <td className="ta-right">
                    {c.status === 'PENDING' ? (
                      <Button
                        size="sm"
                        variant={c.overdue ? 'primary' : 'secondary'}
                        onClick={() => {
                          setMarking(c);
                        }}
                      >
                        <Check size={14} aria-hidden />
                        Mark reported
                      </Button>
                    ) : null}
                  </td>
                </tr>
              ))}
              {rows.length ? null : (
                <tr>
                  <td colSpan={6} className="h-empty">
                    <CheckCircle2 size={18} aria-hidden />
                    <b>{tab === 'PENDING' ? 'Nothing to report' : 'No entries'}</b>
                    <span>Positive results of notifiable tests appear here when verified.</span>
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
      {marking ? (
        <ReportedDialog
          c={marking}
          busy={mark.isPending}
          onSave={(ref, note) => {
            mark.mutate({ c: marking, ref, note });
          }}
          onClose={() => {
            setMarking(null);
          }}
        />
      ) : null}
    </>
  );
}

function ReportedDialog({
  c,
  busy,
  onSave,
  onClose,
}: {
  c: NotifiableCase;
  busy: boolean;
  onSave: (ref: string, note: string) => void;
  onClose: () => void;
}) {
  const [ref, setRef] = useState('');
  const [note, setNote] = useState('');
  return (
    <Modal
      size="sm"
      title={`Reported on ${PORTAL[c.program]}`}
      subtitle={`${c.patientName} · ${c.test}`}
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button
            variant="primary"
            busy={busy}
            disabled={!ref.trim()}
            onClick={() => {
              onSave(ref, note);
            }}
          >
            Save
          </Button>
        </>
      }
    >
      <p className="muted small">Enter the case on the portal first, then record its ID here.</p>
      <div className="field mt-1">
        <label htmlFor="nr-ref">
          Portal ID / acknowledgement no. <span className="req">*</span>
        </label>
        <input
          id="nr-ref"
          className="input mono"
          maxLength={60}
          value={ref}
          onChange={(e) => {
            setRef(e.target.value);
          }}
        />
      </div>
      <div className="field mt-1">
        <label htmlFor="nr-note">Note</label>
        <input
          id="nr-note"
          className="input"
          maxLength={200}
          value={note}
          onChange={(e) => {
            setNote(e.target.value);
          }}
        />
      </div>
    </Modal>
  );
}
