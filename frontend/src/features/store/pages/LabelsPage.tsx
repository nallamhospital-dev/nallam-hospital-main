import { useQuery } from '@tanstack/react-query';
import { Printer } from 'lucide-react';
import { useState } from 'react';
import { formatDate } from '@/shared/lib/format';
import { Barcode } from '@/shared/ui/Barcode';
import { Button } from '@/shared/ui/Button';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchShelf, STORE_KEY } from '../api';

/** Barcode Labels (demo labels.js): Code 128 per batch with batch, expiry and MRP. */
export function LabelsPage() {
  const shelf = useQuery({
    queryKey: [...STORE_KEY, 'shelf', 'CENTRAL_STORE'],
    queryFn: () => fetchShelf('CENTRAL_STORE'),
  });
  const [copies, setCopies] = useState<Record<number, string>>({});
  const batches = (shelf.data?.items ?? []).flatMap((i) =>
    i.batches.map((b) => ({ ...b, name: i.name })),
  );
  const labels = batches.flatMap((b) =>
    Array.from(
      { length: Math.min(200, Math.max(0, Math.floor(Number(copies[b.batchId]) || 0))) },
      (_, k) => ({ ...b, k }),
    ),
  );
  return (
    <>
      <PageHeader
        subtitle="Choose how many labels per batch, then print."
        actions={
          <Button
            variant="primary"
            disabled={labels.length === 0}
            onClick={() => {
              window.print();
            }}
          >
            <Printer aria-hidden="true" />
            Print {labels.length} label(s)
          </Button>
        }
      />
      <section className="inv-workbench card no-print">
        {!shelf.data ? (
          <Spinner dark />
        ) : (
          <div className="table-scroll">
            <table className="table dense">
              <thead>
                <tr>
                  <th>Item</th>
                  <th>Batch</th>
                  <th>Expiry</th>
                  <th>MRP</th>
                  <th>Labels</th>
                </tr>
              </thead>
              <tbody>
                {batches.map((b) => (
                  <tr key={b.batchId}>
                    <td>{b.name}</td>
                    <td className="mono">{b.batchNo}</td>
                    <td>{b.expiryDate ? formatDate(b.expiryDate) : '—'}</td>
                    <td>{b.mrp ?? '—'}</td>
                    <td className="col-qty">
                      <input
                        className="input input-sm"
                        type="number"
                        min={0}
                        max={200}
                        aria-label={`Labels for ${b.name} ${b.batchNo}`}
                        value={copies[b.batchId] ?? ''}
                        onChange={(e) => {
                          setCopies((x) => ({ ...x, [b.batchId]: e.target.value }));
                        }}
                      />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
      <div className="label-sheet pk-print">
        {labels.map((l) => (
          <div key={`${String(l.batchId)}-${String(l.k)}`} className="tube-label">
            <strong>{l.name}</strong>
            <Barcode text={l.batchNo} height={28} />
            <small>
              B {l.batchNo}
              {l.expiryDate ? ` · Exp ${formatDate(l.expiryDate)}` : ''}
              {l.mrp != null ? ` · MRP ${String(l.mrp)}` : ''}
            </small>
          </div>
        ))}
      </div>
    </>
  );
}
