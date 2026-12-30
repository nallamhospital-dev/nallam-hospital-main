import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus, X } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { Button } from '@/shared/ui/Button';
import { fetchItems, fetchKits, LAB_STOCK_KEY, saveKits } from '../stock';

/** What one test uses from the lab's stock (LR-19). Tubes are counted by themselves. */
export function KitsCard({ tariffId, canEdit }: { tariffId: number; canEdit: boolean }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const key = [...LAB_STOCK_KEY, 'kits', tariffId];
  const [draft, setDraft] = useState<{ itemId: string; qty: string }[] | null>(null);
  const items = useQuery({
    queryKey: [...LAB_STOCK_KEY, 'items'],
    queryFn: ({ signal }) => fetchItems(signal),
  });
  const kits = useQuery({
    queryKey: key,
    queryFn: ({ signal }) => fetchKits(tariffId, signal),
  });
  const save = useMutation({
    mutationFn: (rows: { itemId: string; qty: string }[]) =>
      saveKits(
        tariffId,
        rows.map((r) => ({ itemId: Number(r.itemId), qty: Number(r.qty) })),
      ),
    onSuccess: (now) => {
      queryClient.setQueryData(key, now);
      setDraft(null);
      toast('Kits saved.', 'success');
    },
    onError: (e) => {
      toast(errorText(e, 'Could not save the kits.'), 'error');
    },
  });
  if (!items.data || !kits.data) return null;
  const rows = draft ?? kits.data.map((k) => ({ itemId: String(k.itemId), qty: String(k.qty) }));
  const choices = items.data.filter(
    (i) =>
      i.kind !== 'QC' && i.kind !== 'TUBE' && (i.active || rows.some((r) => +r.itemId === i.id)),
  );
  const ready =
    rows.every(
      (r) => r.itemId !== '' && /^\d{1,3}(\.\d{1,2})?$/.test(r.qty) && Number(r.qty) > 0,
    ) && new Set(rows.map((r) => r.itemId)).size === rows.length;
  const change = (n: number, part: Partial<{ itemId: string; qty: string }>) => {
    setDraft(rows.map((r, i) => (i === n ? { ...r, ...part } : r)));
  };
  return (
    <section className="card mt-2">
      <div className="card-head">
        <h2>Kits used by one test</h2>
      </div>
      <div className="card-body">
        <p className="muted small">
          Taken off the lab&apos;s stock when the sample is collected. The tube is counted by
          itself.
        </p>
        {rows.map((r, n) => (
          <div className="kit-row mt-1" key={n}>
            <select
              className="input"
              aria-label={`Kit ${n + 1}`}
              disabled={!canEdit}
              value={r.itemId}
              onChange={(e) => {
                change(n, { itemId: e.target.value });
              }}
            >
              <option value="">Choose an item</option>
              {choices.map((i) => (
                <option key={i.id} value={i.id}>
                  {i.name}
                </option>
              ))}
            </select>
            <input
              className="h-in"
              inputMode="decimal"
              aria-label={`Units of kit ${n + 1}`}
              disabled={!canEdit}
              value={r.qty}
              onChange={(e) => {
                change(n, { qty: e.target.value });
              }}
            />
            {canEdit ? (
              <Button
                size="sm"
                aria-label={`Remove kit ${n + 1}`}
                onClick={() => {
                  setDraft(rows.filter((_, i) => i !== n));
                }}
              >
                <X size={14} aria-hidden />
              </Button>
            ) : null}
          </div>
        ))}
        {rows.length ? null : <p className="muted">No kits set: this test uses only its tube.</p>}
        {canEdit ? (
          <div className="row mt-2">
            <Button
              disabled={!choices.length || rows.length >= 10}
              onClick={() => {
                setDraft([...rows, { itemId: '', qty: '1' }]);
              }}
            >
              <Plus size={14} aria-hidden />
              Add kit
            </Button>
            <Button
              variant="primary"
              busy={save.isPending}
              disabled={draft === null || !ready}
              onClick={() => {
                save.mutate(rows);
              }}
            >
              Save kits
            </Button>
          </div>
        ) : null}
      </div>
    </section>
  );
}
