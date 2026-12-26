import type { Consent } from '../api';

/** The signed consent a guarded test needs (demo hbilling.js "Consent for …"). */
export function ConsentFields({
  tests,
  value,
  onChange,
}: {
  tests: string;
  value: Consent;
  onChange: (c: Consent) => void;
}) {
  return (
    <div className="consent mt-2">
      <strong>Consent for {tests}</strong>
      <div className="form-grid mt-1">
        <div className="field col-6">
          <label htmlFor="consent-by">
            Counselled by <span className="req">*</span>
          </label>
          <input
            id="consent-by"
            className="input"
            maxLength={100}
            placeholder="Name of the counsellor / doctor"
            value={value.counsellor}
            onChange={(e) => {
              onChange({ ...value, counsellor: e.target.value });
            }}
          />
        </div>
        <div className="col-6">
          <label className="check">
            <input
              type="checkbox"
              checked={value.preTestDone}
              onChange={(e) => {
                onChange({ ...value, preTestDone: e.target.checked });
              }}
            />{' '}
            Pre-test counselling done
          </label>
          <label className="check">
            <input
              type="checkbox"
              checked={value.signed}
              onChange={(e) => {
                onChange({ ...value, signed: e.target.checked });
              }}
            />{' '}
            Signed consent form received
          </label>
        </div>
      </div>
    </div>
  );
}
