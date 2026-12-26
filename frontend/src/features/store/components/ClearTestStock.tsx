import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Trash2 } from 'lucide-react';
import { useState } from 'react';
import { apiFetch } from '@/shared/api/http';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { Modal } from '@/shared/ui/Modal';
import { Spinner } from '@/shared/ui/Spinner';

interface Summary {
  items: number;
  batches: number;
  receipts: number;
  kept: { name: string; reason: string }[];
}

type Choice = 'stock' | 'items';

const counted = (n: number, one: string, many: string) => `${String(n)} ${n === 1 ? one : many}`;
const stockText = (s: Summary) =>
  `${counted(s.batches, 'batch', 'batches')} and ${counted(s.receipts, 'receipt', 'receipts')}`;

/**
 * Staging and laptops only (D-060): a tester empties the stock and the Item List without the
 * database. The server does not have this address in production, whatever the screen shows.
 */
export function ClearTestStock() {
  const [open, setOpen] = useState(false);
  const [choice, setChoice] = useState<Choice | null>(null);
  const toast = useToast();
  const queryClient = useQueryClient();
  const preview = useQuery({
    queryKey: ['store', 'test-data'],
    queryFn: () => apiFetch<Summary>('/api/v1/store/test-data'),
    enabled: open,
    staleTime: 0,
    gcTime: 0,
  });
  const clear = useMutation({
    mutationFn: (what: Choice) =>
      apiFetch<Summary>('/api/v1/store/test-data/clear', {
        method: 'POST',
        body: { itemsToo: what === 'items' },
      }),
    onSuccess: async (done, what) => {
      setChoice(null);
      setOpen(false);
      toast(
        what === 'items'
          ? `${counted(done.items, 'item', 'items')}, ${stockText(done)} deleted.`
          : `${stockText(done)} deleted. The Item List is unchanged.`,
        'success',
        'Test stock cleared',
      );
      await queryClient.invalidateQueries();
    },
  });

  const s = preview.data;
  const close = () => {
    setOpen(false);
  };

  return (
    <>
      <button
        type="button"
        className="test-clear"
        aria-label="Clear test stock"
        title="Clear test stock (staging only)"
        onClick={() => {
          setOpen(true);
        }}
      >
        <Trash2 aria-hidden="true" />
      </button>
      {open && !choice ? (
        <Modal
          title="Clear test stock"
          subtitle="Staging only. This button does not exist in production."
          size="md"
          onClose={close}
          footer={
            <>
              <Button onClick={close}>Close</Button>
              <Button
                variant="secondary"
                disabled={!s || s.batches + s.receipts === 0}
                onClick={() => {
                  setChoice('stock');
                }}
              >
                Clear stock only
              </Button>
              <Button
                variant="danger"
                disabled={!s || s.items === 0}
                onClick={() => {
                  setChoice('items');
                }}
              >
                Clear stock and medicines
              </Button>
            </>
          }
        >
          {preview.isError ? (
            <Alert tone="danger">{errorText(preview.error, 'Could not count the stock.')}</Alert>
          ) : !s ? (
            <Spinner dark />
          ) : (
            <>
              <p>
                Can be cleared: <b>{counted(s.items, 'item', 'items')}</b> in the Item List,{' '}
                <b>{stockText(s)}</b>.
              </p>
              {s.kept.length > 0 ? (
                <>
                  <p className="mt-2">
                    Kept with their stock, because they were already used:{' '}
                    <b>{counted(s.kept.length, 'item', 'items')}</b>
                  </p>
                  <ul className="test-clear-kept small">
                    {s.kept.map((k, i) => (
                      <li key={`${k.name}-${String(i)}`}>
                        {k.name} <span className="muted">({k.reason})</span>
                      </li>
                    ))}
                  </ul>
                </>
              ) : null}
            </>
          )}
        </Modal>
      ) : null}
      {open && choice && s ? (
        <ConfirmDialog
          title={choice === 'items' ? 'Delete stock and medicines?' : 'Delete the stock?'}
          message={
            choice === 'items'
              ? `${counted(s.items, 'item', 'items')} in the Item List, with ${stockText(s)}, will be deleted for good. This cannot be undone.`
              : `${stockText(s)} will be deleted for good. The Item List stays. This cannot be undone.`
          }
          confirmLabel="Delete"
          tone="danger"
          icon={Trash2}
          busy={clear.isPending}
          error={clear.isError ? errorText(clear.error, 'Could not clear the stock.') : undefined}
          onConfirm={() => {
            clear.mutate(choice);
          }}
          onCancel={() => {
            clear.reset();
            setChoice(null);
          }}
        />
      ) : null}
    </>
  );
}
