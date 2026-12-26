import { wholeProblem } from '../lib/wholeNumber';

interface QuantityInputProps {
  label: string;
  value: string;
  min?: number;
  max: number;
  disabled?: boolean;
  /** An empty box is fine: nothing of this row is wanted. */
  optional?: boolean;
  /** Replaces the usual words when the quantity is above `max`, e.g. "Only 5 left". */
  tooMany?: string;
  onChange: (text: string) => void;
}

/** A quantity in a table row. It keeps exactly what was typed and says what is wrong with it. */
export function QuantityInput({
  label,
  value,
  min = 1,
  max,
  disabled = false,
  optional = false,
  tooMany,
  onChange,
}: QuantityInputProps) {
  const wrong = disabled || (optional && value === '') ? null : wholeProblem(value, min, max);
  const text = tooMany && wrong && Number(value) > max ? tooMany : wrong;
  return (
    <>
      <input
        className={wrong ? 'input input-sm is-invalid' : 'input input-sm'}
        type="number"
        min={min}
        max={max}
        step={1}
        aria-label={label}
        aria-invalid={wrong ? true : undefined}
        disabled={disabled}
        value={value}
        onChange={(e) => {
          onChange(e.target.value);
        }}
      />
      {text ? <div className="field-error">{text}</div> : null}
    </>
  );
}
