import { useState } from 'react';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import {
  type CallOutcome,
  type CallRole,
  type NewCall,
  OUTCOME_TEXT,
  ROLE_TEXT,
  type ResultTest,
} from '../results';

/**
 * Log call (demo lab/sid.js, LR-28): who was told a critical value and whether they read it back.
 * Failed tries are logged too; only "Informed" with read back lets the doctor verify.
 */
export function CriticalCallDialog({
  test,
  busy,
  onSave,
  onClose,
}: {
  test: ResultTest;
  busy: boolean;
  onSave: (call: NewCall) => void;
  onClose: () => void;
}) {
  const [call, setCall] = useState<NewCall>({
    toName: '',
    toRole: 'DOCTOR',
    phone: '',
    outcome: 'INFORMED',
    readBack: false,
    note: '',
  });
  const set = (part: Partial<NewCall>) => {
    setCall((c) => ({ ...c, ...part }));
  };
  const ready = call.toName.trim() !== '' && (call.outcome !== 'INFORMED' || call.readBack);
  const values = test.rows
    .filter((r) => r.flag === 'LL' || r.flag === 'HH')
    .map((r) => `${r.name} ${r.value ?? ''} ${r.unit ?? ''}`.trim())
    .join(', ');
  return (
    <Modal
      title="Log the call to the doctor"
      subtitle={test.name}
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button
            variant="primary"
            busy={busy}
            disabled={!ready}
            onClick={() => {
              onSave(call);
            }}
          >
            Save call
          </Button>
        </>
      }
    >
      <div className="lx-note danger">Critical: {values}</div>
      <div className="form-grid mt-2">
        <div className="field col-6">
          <label htmlFor="cc-name">
            Spoke to <span className="req">*</span>
          </label>
          <input
            id="cc-name"
            className="input"
            maxLength={120}
            value={call.toName}
            onChange={(e) => {
              set({ toName: e.target.value });
            }}
          />
        </div>
        <div className="field col-6">
          <label htmlFor="cc-role">Role</label>
          <select
            id="cc-role"
            className="input"
            value={call.toRole}
            onChange={(e) => {
              set({ toRole: e.target.value as CallRole });
            }}
          >
            {(Object.keys(ROLE_TEXT) as CallRole[]).map((r) => (
              <option key={r} value={r}>
                {ROLE_TEXT[r]}
              </option>
            ))}
          </select>
        </div>
        <div className="field col-6">
          <label htmlFor="cc-phone">Phone</label>
          <input
            id="cc-phone"
            className="input"
            maxLength={20}
            value={call.phone}
            onChange={(e) => {
              set({ phone: e.target.value });
            }}
          />
        </div>
        <div className="field col-6">
          <label htmlFor="cc-outcome">Outcome</label>
          <select
            id="cc-outcome"
            className="input"
            value={call.outcome}
            onChange={(e) => {
              set({ outcome: e.target.value as CallOutcome, readBack: false });
            }}
          >
            {(Object.keys(OUTCOME_TEXT) as CallOutcome[]).map((o) => (
              <option key={o} value={o}>
                {OUTCOME_TEXT[o]}
              </option>
            ))}
          </select>
        </div>
        {call.outcome === 'INFORMED' ? (
          <div className="field col-12">
            <label className="h-check">
              <input
                type="checkbox"
                checked={call.readBack}
                onChange={(e) => {
                  set({ readBack: e.target.checked });
                }}
              />{' '}
              The value was read back to me correctly
            </label>
          </div>
        ) : null}
        <div className="field col-12">
          <label htmlFor="cc-note">Note</label>
          <input
            id="cc-note"
            className="input"
            maxLength={200}
            value={call.note}
            onChange={(e) => {
              set({ note: e.target.value });
            }}
          />
        </div>
      </div>
    </Modal>
  );
}
