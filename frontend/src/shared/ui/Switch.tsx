import type { ReactNode } from 'react';

interface SwitchProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  disabled?: boolean;
  /** `switch-desc` stacks a bold line over a small explanation (the demo's `.tm-rules .switch`). */
  className?: string;
  children: ReactNode;
}

/** The prototype's label.switch: a checkbox drawn as an on/off switch. */
export function Switch({ checked, onChange, disabled = false, className, children }: SwitchProps) {
  return (
    <label className={className ? `switch ${className}` : 'switch'}>
      <input
        type="checkbox"
        role="switch"
        checked={checked}
        disabled={disabled}
        aria-checked={checked}
        onChange={(e) => {
          onChange(e.target.checked);
        }}
      />
      {children}
    </label>
  );
}
