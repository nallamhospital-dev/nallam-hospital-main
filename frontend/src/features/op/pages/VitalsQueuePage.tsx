import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { HeartPulse } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import {
  fetchVitalsQueue,
  OP_KEY,
  saveVitals,
  STATUS_LABEL,
  STATUS_TONE,
  VITAL_FIELDS,
  type Visit,
} from '../api';
import { VitalChips } from '../components/VitalChips';

/** Vitals Queue (demo op.js vitals): the nurse records vitals before the patient sees the doctor. */
export function VitalsQueuePage() {
  const queue = useQuery({
    queryKey: [...OP_KEY, 'vitals-queue'],
    queryFn: ({ signal }) => fetchVitalsQueue(signal),
    refetchInterval: 30_000,
  });
  const [open, setOpen] = useState<Visit | null>(null);
  return (
    <>
      <PageHeader subtitle="Patients waiting for a doctor today. Vitals are optional; record them when the patient is with you." />
      <section className="card">
        {!queue.data ? (
          <Spinner dark />
        ) : queue.data.length ? (
          <div className="table-scroll">
            <table className="table">
              <thead>
                <tr>
                  <th>Token</th>
                  <th>Patient</th>
                  <th>Doctor</th>
                  <th>Vitals</th>
                  <th>Status</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {queue.data.map((v) => (
                  <tr key={v.id} className={v.emergency ? 'row-er' : undefined}>
                    <td className="mono strong">{v.token}</td>
                    <td>
                      <div className="cell-main">{v.patientName}</div>
                      <div className="cell-sub">
                        {v.uhid} · {v.age}y {v.gender}
                      </div>
                    </td>
                    <td>{v.doctorName}</td>
                    <td>
                      {v.vitals ? (
                        <VitalChips vitals={v.vitals} compact />
                      ) : (
                        <span className="muted small">Not taken</span>
                      )}
                    </td>
                    <td>
                      <Badge tone={STATUS_TONE[v.status]}>{STATUS_LABEL[v.status]}</Badge>
                    </td>
                    <td className="ta-right">
                      <Button
                        size="sm"
                        variant={v.vitals ? 'ghost' : 'primary'}
                        onClick={() => {
                          setOpen(v);
                        }}
                      >
                        {v.vitals ? 'Edit vitals' : 'Record vitals'}
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={HeartPulse} title="No one waiting for vitals" />
        )}
      </section>
      {open ? (
        <VitalsModal
          visit={open}
          onClose={() => {
            setOpen(null);
          }}
        />
      ) : null}
    </>
  );
}

function VitalsModal({ visit, onClose }: { visit: Visit; onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [values, setValues] = useState<Record<string, string>>(() => ({ ...(visit.vitals ?? {}) }));
  const save = useMutation({
    mutationFn: () => {
      const body: Record<string, string> = {};
      for (const [k] of VITAL_FIELDS) {
        const v = values[k]?.trim();
        if (v) body[k] = v;
      }
      return saveVitals(visit.id, body);
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: OP_KEY });
      toast(`Vitals saved for ${visit.token}.`, 'success');
      onClose();
    },
  });
  return (
    <Modal
      title={`Vitals · ${visit.token}`}
      subtitle={`${visit.patientName} · ${visit.uhid}`}
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            busy={save.isPending}
            onClick={() => {
              save.mutate();
            }}
          >
            Save vitals
          </Button>
        </>
      }
    >
      {save.error ? (
        <Alert tone="danger">{errorText(save.error, 'Could not save the vitals.')}</Alert>
      ) : null}
      <div className="vitals-form grid grid-2">
        {VITAL_FIELDS.map(([key, label, unit, hint]) => (
          <div className="field" key={key}>
            <label htmlFor={`v-${key}`}>
              {label} <span className="muted small">{unit}</span>
            </label>
            <input
              id={`v-${key}`}
              className="input"
              inputMode={key === 'bp' ? 'text' : 'decimal'}
              placeholder={hint}
              maxLength={8}
              value={values[key] ?? ''}
              onChange={(e) => {
                setValues((s) => ({ ...s, [key]: e.target.value }));
              }}
            />
          </div>
        ))}
      </div>
    </Modal>
  );
}
