import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ClipboardCheck } from 'lucide-react';
import { useState } from 'react';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { formatDate, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  fetchCount,
  fetchWaitingCounts,
  PHARMACY_KEY,
  reviewCount,
  submitCount,
  type Count,
} from '../api';

/**
 * Daily Stock Count (K10 §8): the pharmacist counts a short list blind — the expected figure shows
 * only after submitting — and a shortage goes to the owner for review. Stock is never changed here.
 */
export function StockCountPage() {
  const { data: me } = useCurrentUser();
  const today = useQuery({
    queryKey: [...PHARMACY_KEY, 'count'],
    queryFn: ({ signal }) => fetchCount(signal),
  });
  const waiting = useQuery({
    queryKey: [...PHARMACY_KEY, 'counts-waiting'],
    queryFn: ({ signal }) => fetchWaitingCounts(signal),
    enabled: hasPermission(me, 'stockcount.review'),
  });
  return (
    <>
      <PageHeader subtitle="Count today's list on the shelf and enter what you find. The system figure shows after you submit." />
      {!today.data ? (
        <Spinner dark />
      ) : today.data.status === 'OPEN' && hasPermission(me, 'stockcount.do') ? (
        <CountForm count={today.data} />
      ) : today.data.lines.length ? (
        <CountResult
          count={today.data}
          review={today.data.status === 'SUBMITTED' && hasPermission(me, 'stockcount.review')}
        />
      ) : (
        <EmptyState icon={ClipboardCheck} title="Today's count is not done yet" />
      )}
      {waiting.data?.some((c) => c.id !== today.data?.id) ? (
        <>
          <h2 className="mt-2">Waiting for review</h2>
          {waiting.data
            .filter((c) => c.id !== today.data?.id)
            .map((c) => (
              <CountResult key={c.id} count={c} review />
            ))}
        </>
      ) : null}
    </>
  );
}

function CountForm({ count }: { count: Count }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [counted, setCounted] = useState<Record<number, string>>({});
  const [remark, setRemark] = useState<Record<number, string>>({});
  const submit = useMutation({
    mutationFn: () =>
      submitCount(
        count.toCount.map((i) => ({
          itemId: i.itemId,
          counted: Number(counted[i.itemId] ?? '0'),
          remark: remark[i.itemId]?.trim() ?? '',
        })),
      ),
    onSuccess: (c) => {
      void queryClient.invalidateQueries({ queryKey: PHARMACY_KEY });
      toast(
        c.status === 'SUBMITTED'
          ? 'Count submitted. The shortage goes to the owner.'
          : 'Count closed. Everything matched.',
        'success',
      );
    },
  });
  const ready = count.toCount.every((i) => (counted[i.itemId] ?? '').trim() !== '');
  if (!count.toCount.length)
    return <EmptyState icon={ClipboardCheck} title="Nothing on the pharmacy shelf to count" />;
  return (
    <section className="card">
      <header className="card-head">
        <h2>Today · {formatDate(count.date)}</h2>
      </header>
      <div className="card-body">
        {submit.error ? (
          <Alert tone="danger">{errorText(submit.error, 'Could not submit the count.')}</Alert>
        ) : null}
        <table className="table dense">
          <thead>
            <tr>
              <th>Medicine</th>
              <th>Counted</th>
              <th>Remark (needed if it differs)</th>
            </tr>
          </thead>
          <tbody>
            {count.toCount.map((i) => (
              <tr key={i.itemId}>
                <td className="strong">{i.itemName}</td>
                <td>
                  <input
                    className="input input-sm"
                    type="number"
                    min={0}
                    aria-label={`Counted ${i.itemName}`}
                    value={counted[i.itemId] ?? ''}
                    onChange={(e) => {
                      setCounted((s) => ({ ...s, [i.itemId]: e.target.value }));
                    }}
                  />{' '}
                  <span className="muted small">{i.unit}</span>
                </td>
                <td>
                  <input
                    className="input input-sm"
                    maxLength={200}
                    aria-label={`Remark for ${i.itemName}`}
                    value={remark[i.itemId] ?? ''}
                    onChange={(e) => {
                      setRemark((s) => ({ ...s, [i.itemId]: e.target.value }));
                    }}
                  />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        <div className="row mt-1">
          <Button
            variant="primary"
            disabled={!ready}
            busy={submit.isPending}
            onClick={() => {
              submit.mutate();
            }}
          >
            Submit count
          </Button>
        </div>
      </div>
    </section>
  );
}

function CountResult({ count, review = false }: { count: Count; review?: boolean }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [note, setNote] = useState('');
  const done = useMutation({
    mutationFn: () => reviewCount(count.id ?? 0, note.trim()),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: PHARMACY_KEY });
      toast('Count reviewed.', 'success');
    },
  });
  return (
    <section className="card mb-2">
      <header className="card-head">
        <h2>
          {formatDate(count.date)}
          {count.countedBy ? (
            <span className="muted small"> · counted by {count.countedBy}</span>
          ) : null}
        </h2>
        <Badge tone={count.status === 'SUBMITTED' ? 'warning' : 'success'}>
          {count.status === 'SUBMITTED'
            ? 'Shortage · waiting for review'
            : count.status === 'REVIEWED'
              ? 'Reviewed'
              : 'Matched'}
        </Badge>
      </header>
      <div className="table-scroll">
        <table className="table dense">
          <thead>
            <tr>
              <th>Medicine</th>
              <th className="ta-right">System</th>
              <th className="ta-right">Counted</th>
              <th className="ta-right">Difference</th>
              <th className="ta-right">Value</th>
              <th>Remark</th>
            </tr>
          </thead>
          <tbody>
            {count.lines.map((l) => (
              <tr key={l.itemId}>
                <td className="strong">{l.itemName}</td>
                <td className="ta-right">{l.expected}</td>
                <td className="ta-right">{l.counted}</td>
                <td className="ta-right">{l.difference === 0 ? '—' : l.difference}</td>
                <td className="ta-right">{l.value ? formatRupees(l.value) : ''}</td>
                <td>{l.remark ?? ''}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {count.reviewNote ? (
        <div className="card-body muted small">Review: {count.reviewNote}</div>
      ) : null}
      {review ? (
        <div className="card-body">
          {done.error ? (
            <Alert tone="danger">{errorText(done.error, 'Could not save the review.')}</Alert>
          ) : null}
          <div className="row">
            <input
              className="input"
              aria-label="Review note"
              placeholder="What you found (optional)"
              maxLength={200}
              value={note}
              onChange={(e) => {
                setNote(e.target.value);
              }}
            />
            <Button
              variant="primary"
              busy={done.isPending}
              onClick={() => {
                done.mutate();
              }}
            >
              Mark reviewed
            </Button>
          </div>
        </div>
      ) : null}
    </section>
  );
}
