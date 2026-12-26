import { useMutation } from '@tanstack/react-query';
import { Ban, FileText, FlaskConical, X } from 'lucide-react';
import { ApiRequestError } from '@/shared/api/http';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { FilePicker } from '@/shared/ui/FilePicker';
import { PRIORITY_LABEL, uploadPrescription, type LabPriority } from '../api';
import type { LabRequest } from '../request';
import { ConsentFields } from './ConsentFields';

export interface BilledTest {
  name: string;
  rxRequired: boolean;
  consentRequired: boolean;
  pregnancyRange: boolean;
}

const names = (tests: BilledTest[]) => tests.map((t) => t.name).join(', ');

/** What the counter asks when a bill has lab tests (demo hbilling.js drawLab). */
export function LabRequestCard({
  tests,
  patient,
  source,
  value,
  onChange,
}: {
  tests: BilledTest[];
  patient: { id: number; gender: string; ageYears: number } | null;
  source: 'PATIENT' | 'OUTSIDE' | 'DOCTOR';
  value: LabRequest;
  onChange: (change: Partial<LabRequest>) => void;
}) {
  const upload = useMutation({
    mutationFn: (file: File) => uploadPrescription(patient?.id ?? 0, file),
    onSuccess: (prescription) => {
      onChange({ prescription });
    },
  });
  const guarded = tests.filter((t) => t.rxRequired);
  const consent = tests.filter((t) => t.consentRequired);
  const ranged = tests.filter((t) => t.pregnancyRange);
  const mayBePregnant =
    patient?.gender === 'F' &&
    patient.ageYears >= 12 &&
    patient.ageYears <= 55 &&
    ranged.length > 0;
  return (
    <section className="card">
      <header className="card-head">
        <div>
          <h2>
            <FlaskConical className="ic-inline" aria-hidden="true" /> 4 · Lab request
          </h2>
          <p className="muted small">The bill gives one sample number (SID) and a lab token.</p>
        </div>
      </header>
      <div className="card-body">
        {source === 'PATIENT' && guarded.length ? (
          <div className="alert alert-danger mb-2" role="alert">
            <Ban aria-hidden="true" />
            <div>
              <strong>{names(guarded)}</strong> needs a doctor&apos;s prescription. Remove it or
              change “Requested by”.
            </div>
          </div>
        ) : null}
        {source === 'OUTSIDE' ? (
          <div className="field mb-2">
            <span className="label">
              Prescription <span className="req">*</span>
            </span>
            {value.prescription ? (
              <div className="rx-file">
                <FileText aria-hidden="true" />
                <span className="grow">
                  <strong>{value.prescription.name}</strong>
                  <small>attached</small>
                </span>
                <Button
                  variant="ghost"
                  size="sm"
                  aria-label="Remove prescription"
                  onClick={() => {
                    onChange({ prescription: null });
                  }}
                >
                  <X aria-hidden="true" />
                </Button>
              </div>
            ) : (
              <div className="row">
                <FilePicker
                  label={upload.isPending ? 'Attaching…' : 'Upload photo / PDF'}
                  accept="image/jpeg,image/png,application/pdf"
                  disabled={!patient || upload.isPending}
                  onPick={(file) => {
                    upload.mutate(file);
                  }}
                />
                <span className="muted small">
                  {patient ? 'Phone photo or scanned copy, up to 8 MB' : 'Select the patient first'}
                </span>
              </div>
            )}
            {upload.error ? (
              <Alert tone="danger">
                {upload.error instanceof ApiRequestError
                  ? upload.error.message
                  : 'The file could not be uploaded. Try again.'}
              </Alert>
            ) : null}
          </div>
        ) : null}
        <div className="form-grid">
          <div className="field col-6">
            <span className="label">Priority</span>
            <div className="seg seg-full" role="group" aria-label="Priority">
              {(Object.keys(PRIORITY_LABEL) as LabPriority[]).map((p) => (
                <button
                  key={p}
                  type="button"
                  className={value.priority === p ? 'seg-btn active' : 'seg-btn'}
                  aria-pressed={value.priority === p}
                  onClick={() => {
                    onChange({ priority: p });
                  }}
                >
                  {PRIORITY_LABEL[p]}
                </button>
              ))}
            </div>
          </div>
          <div className="field col-6">
            <label htmlFor="lab-notes">Clinical notes</label>
            <input
              id="lab-notes"
              className="input"
              maxLength={200}
              placeholder="Optional — e.g. fasting 12 h"
              value={value.clinicalNotes}
              onChange={(e) => {
                onChange({ clinicalNotes: e.target.value });
              }}
            />
          </div>
          {mayBePregnant ? (
            <div className="field col-12">
              <span className="label">
                Is the patient pregnant?{' '}
                <span className="muted">(the normal ranges of {names(ranged)} depend on it)</span>
              </span>
              <div className="seg" role="group" aria-label="Pregnant">
                {(
                  [
                    [true, 'Yes'],
                    [false, 'No'],
                    [null, 'Not known'],
                  ] as const
                ).map(([v, label]) => (
                  <button
                    key={label}
                    type="button"
                    className={value.pregnant === v ? 'seg-btn active' : 'seg-btn'}
                    aria-pressed={value.pregnant === v}
                    onClick={() => {
                      onChange({ pregnant: v });
                    }}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>
          ) : null}
        </div>
        {consent.length ? (
          <ConsentFields
            tests={names(consent)}
            value={value.consent}
            onChange={(c) => {
              onChange({ consent: c });
            }}
          />
        ) : null}
      </div>
    </section>
  );
}
