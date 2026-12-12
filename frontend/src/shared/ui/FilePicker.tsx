import { Upload } from 'lucide-react';
import { useRef } from 'react';

/** The demo's "Upload" button: a styled label around a hidden file input. */
export function FilePicker({
  label,
  accept,
  disabled = false,
  onPick,
}: {
  label: string;
  accept: string;
  disabled?: boolean;
  onPick: (file: File) => void;
}) {
  const input = useRef<HTMLInputElement>(null);
  return (
    <label className={disabled ? 'btn btn-secondary btn-sm disabled' : 'btn btn-secondary btn-sm'}>
      <Upload aria-hidden="true" />
      {label}
      <input
        ref={input}
        type="file"
        accept={accept}
        hidden
        disabled={disabled}
        onChange={(e) => {
          const file = e.target.files?.[0];
          if (file) onPick(file);
          if (input.current) input.current.value = '';
        }}
      />
    </label>
  );
}
