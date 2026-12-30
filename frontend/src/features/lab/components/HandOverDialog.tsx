import { useState } from 'react';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import type { HandOver, HandTo } from '../reports';

const WHO: Record<HandTo, string> = {
  SELF: 'The patient',
  ATTENDER: 'Attender',
  DOCTOR_STAFF: "Referring doctor's staff",
};

/** Counter hand-over (LR-16); a confidential report also needs counselling and, for someone else,
 *  the patient's written authorisation (LR-26). The server checks the bill balance. */
export function HandOverDialog({
  patientName,
  confidential,
  busy,
  onSave,
  onClose,
}: {
  patientName: string;
  confidential: boolean;
  busy: boolean;
  onSave: (h: HandOver) => void;
  onClose: () => void;
}) {
  const [h, setH] = useState<HandOver>({
    to: 'SELF',
    name: '',
    counselled: false,
    authorised: false,
  });
  const other = h.to !== 'SELF';
  const ready =
    (!other || h.name.trim() !== '') &&
    (!confidential || (h.counselled && (!other || h.authorised)));
  return (
    <Modal
      size="sm"
      title="Hand over the report"
      subtitle={patientName}
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button
            variant="primary"
            busy={busy}
            disabled={!ready}
            onClick={() => {
              onSave(h);
            }}
          >
            Hand over
          </Button>
        </>
      }
    >
      <div className="field">
        <label htmlFor="ho-to">Collected by</label>
        <select
          id="ho-to"
          className="input"
          value={h.to}
          onChange={(e) => {
            setH({ ...h, to: e.target.value as HandTo, authorised: false });
          }}
        >
          {(Object.keys(WHO) as HandTo[]).map((k) => (
            <option key={k} value={k}>
              {WHO[k]}
            </option>
          ))}
        </select>
      </div>
      {other ? (
        <div className="field mt-1">
          <label htmlFor="ho-name">
            Name <span className="req">*</span>
          </label>
          <input
            id="ho-name"
            className="input"
            maxLength={120}
            value={h.name}
            onChange={(e) => {
              setH({ ...h, name: e.target.value });
            }}
          />
        </div>
      ) : null}
      {confidential ? (
        <label className="h-check mt-1">
          <input
            type="checkbox"
            checked={h.counselled}
            onChange={(e) => {
              setH({ ...h, counselled: e.target.checked });
            }}
          />{' '}
          Post-test counselling done
        </label>
      ) : null}
      {confidential && other ? (
        <label className="h-check mt-1">
          <input
            type="checkbox"
            checked={h.authorised}
            onChange={(e) => {
              setH({ ...h, authorised: e.target.checked });
            }}
          />{' '}
          Written authorisation from the patient seen
        </label>
      ) : null}
    </Modal>
  );
}
