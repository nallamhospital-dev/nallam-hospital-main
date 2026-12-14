import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ListOrdered, Megaphone, RotateCcw, SkipForward } from 'lucide-react';
import { useState } from 'react';
import { useNavigate } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  callNext,
  fetchDoctorsToday,
  fetchQueue,
  OP_KEY,
  queueAction,
  STATUS_LABEL,
  STATUS_TONE,
  TYPE_LABEL,
  type Visit,
} from '../api';
import { VitalChips } from '../components/VitalChips';

/**
 * Doctor Queue (demo op.js queue): a doctor sees their own queue; anyone else with the
 * consultation responsibility picks the doctor first. Call next, skip and restore follow K05 §5.
 */
export function DoctorQueuePage() {
  const navigate = useNavigate();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [doctorId, setDoctorId] = useState<number | null>(null);
  const queue = useQuery({
    queryKey: [...OP_KEY, 'queue', doctorId],
    queryFn: ({ signal }) => fetchQueue(doctorId, signal),
    refetchInterval: 20_000,
    retry: false,
  });
  const needsDoctor =
    queue.error instanceof ApiRequestError && queue.error.code === 'NO_DOCTOR_PROFILE';
  const doctors = useQuery({
    queryKey: [...OP_KEY, 'doctors-today'],
    queryFn: ({ signal }) => fetchDoctorsToday(signal),
    enabled: needsDoctor || doctorId !== null,
  });
  const refresh = () => void queryClient.invalidateQueries({ queryKey: OP_KEY });
  const open = (v: Visit) => {
    void navigate(`/op/visits/${String(v.id)}${doctorId ? `?doctor=${String(doctorId)}` : ''}`);
  };
  const next = useMutation({
    mutationFn: () => callNext(doctorId),
    onSuccess: (v) => {
      refresh();
      toast(`Calling ${v.token} · ${v.patientName}.`, 'info');
      open(v);
    },
  });
  const act = useMutation({
    mutationFn: ({ v, action }: { v: Visit; action: 'call' | 'skip' | 'restore' }) =>
      queueAction(v.id, action, doctorId),
    onSuccess: (v, { action }) => {
      refresh();
      if (action === 'call') open(v);
    },
  });
  const rows = queue.data ?? [];
  const current = rows.find((v) => v.status === 'IN_CONSULTATION');
  const waiting = rows.filter((v) => v.status === 'WAITING' || v.status === 'VITALS_DONE');
  const others = rows.filter((v) => !waiting.includes(v) && v !== current);
  const error = next.error ?? act.error;
  return (
    <>
      <PageHeader
        subtitle="Call the next patient, skip one who is not here, and open the case sheet."
        actions={
          doctorId !== null || needsDoctor ? (
            <select
              className="input"
              aria-label="Doctor"
              value={doctorId ?? ''}
              onChange={(e) => {
                setDoctorId(e.target.value ? Number(e.target.value) : null);
              }}
            >
              <option value="">Choose a doctor…</option>
              {(doctors.data ?? []).map((d) => (
                <option key={d.id} value={d.id}>
                  {d.name} · {d.departmentName}
                </option>
              ))}
            </select>
          ) : (
            <Button
              variant="primary"
              busy={next.isPending}
              disabled={!waiting.length}
              onClick={() => {
                next.mutate();
              }}
            >
              <Megaphone aria-hidden="true" />
              Call next
            </Button>
          )
        }
      />
      {error ? (
        <Alert tone="danger">{errorText(error, 'Could not update the queue.')}</Alert>
      ) : null}
      {needsDoctor && doctorId === null ? (
        <EmptyState icon={ListOrdered} title="Choose a doctor to see their queue" />
      ) : !queue.data ? (
        queue.isError && !needsDoctor ? (
          <Alert tone="danger">{errorText(queue.error, 'Could not load the queue.')}</Alert>
        ) : (
          <Spinner dark />
        )
      ) : (
        <>
          {doctorId !== null ? (
            <div className="row mb-2">
              <Button
                variant="primary"
                busy={next.isPending}
                disabled={!waiting.length}
                onClick={() => {
                  next.mutate();
                }}
              >
                <Megaphone aria-hidden="true" />
                Call next
              </Button>
            </div>
          ) : null}
          {current ? (
            <section className="visit-hero mb-2">
              <div className="row-between">
                <div>
                  <div className="muted small">With the doctor</div>
                  <div className="token-mid">{current.token}</div>
                  <strong>{current.patientName}</strong>{' '}
                  <span className="muted small">
                    {current.uhid} · {current.age}y {current.gender}
                  </span>
                </div>
                <Button
                  variant="primary"
                  onClick={() => {
                    open(current);
                  }}
                >
                  Open case sheet
                </Button>
              </div>
              {current.vitals ? <VitalChips vitals={current.vitals} /> : null}
            </section>
          ) : null}
          <section className="card">
            <header className="card-head">
              <h2>Waiting ({waiting.length})</h2>
            </header>
            {waiting.length ? (
              <QueueTable
                rows={waiting}
                busy={act.isPending}
                onAct={(v, action) => {
                  act.mutate({ v, action });
                }}
              />
            ) : (
              <EmptyState icon={ListOrdered} title="No one waiting" />
            )}
          </section>
          {others.length ? (
            <section className="card mt-2">
              <header className="card-head">
                <h2>Seen and skipped today</h2>
              </header>
              <QueueTable
                rows={others}
                busy={act.isPending}
                onAct={(v, action) => {
                  act.mutate({ v, action });
                }}
                onOpen={open}
              />
            </section>
          ) : null}
        </>
      )}
    </>
  );
}

function QueueTable({
  rows,
  busy,
  onAct,
  onOpen,
}: {
  rows: Visit[];
  busy: boolean;
  onAct: (v: Visit, action: 'call' | 'skip' | 'restore') => void;
  onOpen?: (v: Visit) => void;
}) {
  return (
    <div className="table-scroll">
      <table className="table">
        <thead>
          <tr>
            <th>Token</th>
            <th>Patient</th>
            <th>Type</th>
            <th>Vitals</th>
            <th>Status</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {rows.map((v) => (
            <tr key={v.id} className={v.emergency ? 'row-er' : undefined}>
              <td className="mono strong">{v.token}</td>
              <td>
                <div className="cell-main">{v.patientName}</div>
                <div className="cell-sub">
                  {v.uhid} · {v.age}y {v.gender}
                  {v.allergies ? ` · Allergy: ${v.allergies}` : ''}
                </div>
              </td>
              <td>{TYPE_LABEL[v.visitType]}</td>
              <td>
                {v.vitals ? (
                  <VitalChips vitals={v.vitals} compact />
                ) : (
                  <span className="muted small">—</span>
                )}
              </td>
              <td>
                <Badge tone={STATUS_TONE[v.status]}>{STATUS_LABEL[v.status]}</Badge>
                {v.skips ? <span className="muted small"> · skipped {v.skips}×</span> : null}
              </td>
              <td className="ta-right">
                <div className="row-actions">
                  {v.status === 'WAITING' || v.status === 'VITALS_DONE' ? (
                    <>
                      <Button
                        size="sm"
                        disabled={busy}
                        onClick={() => {
                          onAct(v, 'call');
                        }}
                      >
                        <Megaphone aria-hidden="true" />
                        Call
                      </Button>
                      <Button
                        size="sm"
                        variant="ghost"
                        disabled={busy}
                        onClick={() => {
                          onAct(v, 'skip');
                        }}
                      >
                        <SkipForward aria-hidden="true" />
                        Skip
                      </Button>
                    </>
                  ) : null}
                  {v.status === 'NO_SHOW' ? (
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={busy}
                      onClick={() => {
                        onAct(v, 'restore');
                      }}
                    >
                      <RotateCcw aria-hidden="true" />
                      Back to queue
                    </Button>
                  ) : null}
                  {onOpen && v.status !== 'NO_SHOW' ? (
                    <Button
                      size="sm"
                      variant="ghost"
                      onClick={() => {
                        onOpen(v);
                      }}
                    >
                      Open
                    </Button>
                  ) : null}
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
