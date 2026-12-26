import { useMutation } from '@tanstack/react-query';
import { FileText, FlaskConical } from 'lucide-react';
import { useState } from 'react';
import { ApiRequestError } from '@/shared/api/http';
import { formatDateTime } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { CONTAINER, giveConsent, PRIORITY_LABEL, prescriptionUrl, type LabVisit } from '../api';
import { consentComplete, NO_CONSENT } from '../request';
import { ConsentFields } from './ConsentFields';
import { Tube } from './Tube';

/** The lab part of a bill: SID, token, tubes to draw and a consent that is still missing. */
export function LabVisitCard({
  visit: v,
  canGiveConsent,
  onChanged,
}: {
  visit: LabVisit;
  canGiveConsent: boolean;
  onChanged: (visit: LabVisit) => void;
}) {
  const [consent, setConsent] = useState(NO_CONSENT);
  const save = useMutation({
    mutationFn: () => giveConsent(v.id, consent),
    onSuccess: onChanged,
  });
  const cancelled = v.status === 'CANCELLED';
  const missing = v.consentNeeded && !v.consentGiven && !cancelled;
  return (
    <section className="card mt-2">
      <header className="card-head">
        <h2>
          <FlaskConical className="ic-inline" aria-hidden="true" /> Lab · SID{' '}
          <span className="mono">{v.sid}</span> · Token {v.token}
        </h2>
        <div className="row">
          {cancelled ? <Badge tone="muted">Cancelled</Badge> : null}
          <Badge tone={v.priority === 'ROUTINE' ? 'muted' : 'danger'}>
            {PRIORITY_LABEL[v.priority]}
          </Badge>
          {v.prescription ? (
            <a
              className="btn btn-ghost btn-sm"
              href={prescriptionUrl(v.id)}
              target="_blank"
              rel="noreferrer"
            >
              <FileText aria-hidden="true" />
              Prescription
            </a>
          ) : null}
        </div>
      </header>
      <div className="card-body">
        <p className="muted small">
          Report ready on {formatDateTime(v.reportDueAt)} · kept {v.reportKeepDays} days
          {v.clinicalNotes ? ` · ${v.clinicalNotes}` : ''}
        </p>
        {missing ? (
          <div className="mt-1">
            <Alert tone="warning">
              The signed consent is missing. The sample cannot be taken without it.
            </Alert>
            {canGiveConsent ? (
              <>
                {save.error ? (
                  <Alert tone="danger">
                    {save.error instanceof ApiRequestError
                      ? save.error.message
                      : 'The server could not be reached. Try again.'}
                  </Alert>
                ) : null}
                <ConsentFields tests="these tests" value={consent} onChange={setConsent} />
                <Button
                  variant="primary"
                  size="sm"
                  className="mt-1"
                  busy={save.isPending}
                  disabled={!consentComplete(consent)}
                  onClick={() => {
                    save.mutate();
                  }}
                >
                  Save consent
                </Button>
              </>
            ) : null}
          </div>
        ) : null}
      </div>
      <div className="table-scroll">
        <table className="table dense">
          <thead>
            <tr>
              <th>Tube</th>
              <th>Sample</th>
              <th>Tests</th>
            </tr>
          </thead>
          <tbody>
            {v.tubes.map((t) => (
              <tr key={t.code}>
                <td className="mono">{t.code}</td>
                <td>
                  <span className="tm-tube">
                    <Tube container={t.container} />
                    <span>
                      {t.sampleType}
                      <small>{CONTAINER[t.container].name}</small>
                    </span>
                  </span>
                </td>
                <td>{t.tests.join(', ')}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}
