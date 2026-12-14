import type { ReactNode } from 'react';

/**
 * One setting: what it does on the left, its switch on the right (D-052). Rows stack inside
 * `.setting-rows`, separated by a thin line, so a group of switches reads as one panel.
 */
export function SettingRow({
  title,
  description,
  checked,
  disabled = false,
  onChange,
}: {
  title: string;
  description?: ReactNode;
  checked: boolean;
  disabled?: boolean;
  onChange: (on: boolean) => void;
}) {
  return (
    <label className="setting-row">
      <span className="setting-row-text">
        <span className="setting-row-title">{title}</span>
        {description ? <span className="setting-row-desc">{description}</span> : null}
      </span>
      <span className="switch">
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
      </span>
    </label>
  );
}
