import { Banknote, CreditCard, Smartphone } from 'lucide-react';
import { formatRupees } from '@/shared/lib/format';
import type { PayMode } from '../api';
import type { PayState } from '../pay';

const MODES: readonly [PayMode, string, typeof Banknote][] = [
  ['CASH', 'Cash', Banknote],
  ['UPI', 'UPI', Smartphone],
  ['CARD', 'Card', CreditCard],
];

/** The demo's payPanel(): mode buttons, a fixed amount, cash given → change, or a reference. */
export function PayPanel({
  amount,
  label,
  value,
  onChange,
  refund = false,
  cashRequired = false,
  cashError = null,
}: {
  amount: number;
  label: string;
  value: PayState;
  onChange: (next: PayState) => void;
  /** Money going out: the exact amount is given back, so there is no cash to count in. */
  refund?: boolean;
  /** Marks the cash given with a star; the screen itself refuses to save without it. */
  cashRequired?: boolean;
  cashError?: string | null;
}) {
  const tendered = Number(value.tendered);
  return (
    <div className="paypanel">
      <div className="seg seg-full" role="group" aria-label="Payment mode">
        {MODES.map(([mode, text, Icon]) => (
          <button
            key={mode}
            type="button"
            className={value.mode === mode ? 'seg-btn active' : 'seg-btn'}
            aria-pressed={value.mode === mode}
            onClick={() => {
              onChange({ ...value, mode });
            }}
          >
            <Icon aria-hidden="true" />
            {text}
          </button>
        ))}
      </div>
      <div className="form-grid mt-1">
        <div className="field col-6">
          <label htmlFor="pay-amount">{label}</label>
          <div className="input-prefix">
            <span>₹</span>
            <input id="pay-amount" className="input" value={amount.toFixed(2)} readOnly />
          </div>
        </div>
        {value.mode === 'CASH' && refund ? null : value.mode === 'CASH' ? (
          <div className={cashError ? 'field col-6 has-error' : 'field col-6'}>
            <label htmlFor="pay-tendered">
              Cash given by patient{cashRequired ? <span className="req"> *</span> : null}
            </label>
            <div className="input-prefix">
              <span>₹</span>
              <input
                id="pay-tendered"
                className="input"
                type="number"
                min={0}
                step={1}
                placeholder={cashRequired ? '' : String(amount)}
                aria-invalid={cashError ? true : undefined}
                value={value.tendered}
                onChange={(e) => {
                  onChange({ ...value, tendered: e.target.value });
                }}
              />
            </div>
            {cashError ? <span className="field-error">{cashError}</span> : null}
            <div className="field-hint">
              {value.tendered && tendered ? (
                tendered >= amount ? (
                  <>
                    Return change: <strong>{formatRupees(tendered - amount)}</strong>
                  </>
                ) : (
                  <span className="text-danger">Short by {formatRupees(amount - tendered)}</span>
                )
              ) : null}
            </div>
          </div>
        ) : (
          <div className="field col-6">
            <label htmlFor="pay-ref">Transaction reference</label>
            <input
              id="pay-ref"
              className="input"
              maxLength={40}
              placeholder="UPI / card reference"
              value={value.reference}
              onChange={(e) => {
                onChange({ ...value, reference: e.target.value });
              }}
            />
          </div>
        )}
      </div>
    </div>
  );
}
