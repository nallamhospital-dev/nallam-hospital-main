import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Trash2, UserPlus } from 'lucide-react';
import { useState } from 'react';
import { apiFetch } from '@/shared/api/http';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import { Spinner } from '@/shared/ui/Spinner';
import { messageOf } from '../errors';

interface Person {
  id: number;
  name: string;
}

const base = (id: number) => `/api/v1/masters/stock-locations/${String(id)}/staff`;

/** Who works at a place (D-046): they ask the store for stock and record its use. */
export function PlaceStaffModal({
  place,
  onClose,
}: {
  place: { id: number; name: string };
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const key = ['place-staff', place.id] as const;
  const [pick, setPick] = useState('');
  const members = useQuery({ queryKey: key, queryFn: () => apiFetch<Person[]>(base(place.id)) });
  const candidates = useQuery({
    queryKey: ['place-staff', 'candidates'],
    queryFn: () => apiFetch<Person[]>('/api/v1/masters/stock-locations/staff-candidates'),
  });
  const change = useMutation({
    mutationFn: (p: { add: boolean; userId: number }) =>
      p.add
        ? apiFetch<Person[]>(base(place.id), { method: 'POST', body: { userId: p.userId } })
        : apiFetch<Person[]>(`${base(place.id)}/${String(p.userId)}`, { method: 'DELETE' }),
    onSuccess: (list) => {
      queryClient.setQueryData(key, list);
      setPick('');
    },
  });
  const inPlace = new Set(members.data?.map((m) => m.id));
  return (
    <Modal
      title={`Staff · ${place.name}`}
      subtitle="They ask the store for this place's stock and record its use."
      onClose={onClose}
    >
      {change.error ? <Alert tone="danger">{messageOf(change.error)}</Alert> : null}
      <div className="row mb-2">
        <select
          className="input"
          aria-label="Add staff"
          value={pick}
          onChange={(e) => {
            setPick(e.target.value);
          }}
        >
          <option value="">Add a person…</option>
          {candidates.data
            ?.filter((c) => !inPlace.has(c.id))
            .map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
        </select>
        <Button
          variant="primary"
          disabled={!pick}
          busy={change.isPending}
          onClick={() => {
            change.mutate({ add: true, userId: Number(pick) });
          }}
        >
          <UserPlus aria-hidden="true" />
          Add
        </Button>
      </div>
      {!members.data ? (
        <Spinner dark />
      ) : members.data.length ? (
        <table className="table dense">
          <tbody>
            {members.data.map((m) => (
              <tr key={m.id}>
                <td>{m.name}</td>
                <td className="ta-right">
                  <Button
                    variant="ghost"
                    size="sm"
                    aria-label={`Remove ${m.name}`}
                    onClick={() => {
                      change.mutate({ add: false, userId: m.id });
                    }}
                  >
                    <Trash2 aria-hidden="true" />
                  </Button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : (
        <p className="muted small">No staff yet.</p>
      )}
    </Modal>
  );
}
