import { formatRupees } from '@/shared/lib/format';
import { countTotal, type Count } from '../api';

/** The demo's denomGrid(): one box per note, its value under it, the total at the end. */
export function DenominationGrid({
  notes,
  value,
  onChange,
}: {
  notes: readonly number[];
  value: Count;
  onChange: (next: Count) => void;
}) {
  return (
    <div className="denom-grid">
      {notes.map((d) => {
        const n = value[String(d)] ?? 0;
        return (
          <label key={d} className="denom">
            <span>₹{d}</span>
            <input
              className="input"
              type="number"
              min={0}
              step={1}
              inputMode="numeric"
              aria-label={`Number of ₹${String(d)}`}
              placeholder="0"
              value={n || ''}
              onChange={(e) => {
                const pieces = Math.max(0, Math.floor(Number(e.target.value) || 0));
                const rest = Object.entries(value).filter(([note]) => note !== String(d));
                onChange(Object.fromEntries(pieces ? [...rest, [String(d), pieces]] : rest));
              }}
            />
            <small>{formatRupees(d * n)}</small>
          </label>
        );
      })}
      <div className="denom-total">
        <span>Total cash counted</span>
        <strong>{formatRupees(countTotal(value))}</strong>
      </div>
    </div>
  );
}
