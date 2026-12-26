import { FileUp } from 'lucide-react';
import { useState } from 'react';
import { Spinner } from '@/shared/ui/Spinner';

/** Drop the supplier's bill, or click to choose it. */
export function BillDrop({ busy, onFile }: { busy: boolean; onFile: (file: File) => void }) {
  const [over, setOver] = useState(false);
  return (
    <label
      className={`dropzone bi-drop${over ? ' over' : ''}${busy ? ' disabled' : ''}`}
      onDragOver={(e) => {
        e.preventDefault();
        setOver(true);
      }}
      onDragLeave={() => {
        setOver(false);
      }}
      onDrop={(e) => {
        e.preventDefault();
        setOver(false);
        const file = e.dataTransfer.files[0];
        if (file && !busy) onFile(file);
      }}
    >
      {busy ? <Spinner dark /> : <FileUp aria-hidden="true" />}
      <strong>{busy ? 'Reading the bill…' : "Drop the supplier's bill here"}</strong>
      <span className="muted small">
        {busy
          ? 'Matching each medicine to your Item List'
          : 'or click to choose an Excel or CSV file'}
      </span>
      <input
        type="file"
        accept=".csv,.xlsx,text/csv"
        className="sr-only"
        aria-label="Import supplier bill"
        disabled={busy}
        onChange={(e) => {
          const file = e.target.files?.[0];
          if (file) onFile(file);
          e.target.value = '';
        }}
      />
    </label>
  );
}
