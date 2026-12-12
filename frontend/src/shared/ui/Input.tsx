import { Eye, EyeOff, type LucideIcon } from 'lucide-react';
import { useState, type InputHTMLAttributes, type Ref } from 'react';

interface InputProps extends InputHTMLAttributes<HTMLInputElement> {
  icon?: LucideIcon;
  invalid?: boolean;
  ref?: Ref<HTMLInputElement>;
}

export function Input({ icon: Icon, invalid = false, className, ref, ...rest }: InputProps) {
  const input = (
    <input
      ref={ref}
      className={className ? `input ${className}` : 'input'}
      aria-invalid={invalid || undefined}
      {...rest}
    />
  );
  if (!Icon) return input;
  return (
    <div className="input-icon">
      <Icon aria-hidden="true" />
      {input}
    </div>
  );
}

/** Password box with the prototype's show / hide eye button. */
export function PasswordInput({ icon: Icon, invalid = false, ref, ...rest }: InputProps) {
  const [shown, setShown] = useState(false);
  return (
    <div className="input-icon">
      {Icon ? <Icon aria-hidden="true" /> : null}
      <input
        ref={ref}
        className="input"
        type={shown ? 'text' : 'password'}
        aria-invalid={invalid || undefined}
        spellCheck={false}
        autoCapitalize="off"
        {...rest}
      />
      <button
        type="button"
        className="input-suffix"
        aria-label={shown ? 'Hide password' : 'Show password'}
        onClick={() => {
          setShown((s) => !s);
        }}
      >
        {shown ? <EyeOff aria-hidden="true" /> : <Eye aria-hidden="true" />}
      </button>
    </div>
  );
}
