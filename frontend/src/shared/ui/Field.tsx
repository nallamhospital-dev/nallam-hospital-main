import type { ReactNode } from 'react';

interface FieldProps {
  label: ReactNode;
  htmlFor: string;
  hint?: string;
  error?: string | undefined;
  /** Marks the field red without a message of its own (the form shows one message). */
  invalid?: boolean;
  /** Grid width in a `.form-grid`, e.g. `col-6`. */
  className?: string;
  children: ReactNode;
}

/** Label, control, then hint or error, as `.field` in the prototype. */
export function Field({
  label,
  htmlFor,
  hint,
  error,
  invalid = false,
  className,
  children,
}: FieldProps) {
  const classes = ['field'];
  if (error || invalid) classes.push('has-error');
  if (className) classes.push(className);
  return (
    <div className={classes.join(' ')}>
      <label htmlFor={htmlFor}>{label}</label>
      {children}
      {error ? (
        <span className="field-error" id={`${htmlFor}-error`}>
          {error}
        </span>
      ) : hint ? (
        <span className="field-hint" id={`${htmlFor}-hint`}>
          {hint}
        </span>
      ) : null}
    </div>
  );
}
