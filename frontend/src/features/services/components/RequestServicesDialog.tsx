import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Send } from 'lucide-react';
import { useState } from 'react';
import { PatientPicker } from '@/features/billing/components/PatientPicker';
import type { PatientRow } from '@/features/patient/api';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import {
  categoryLabel,
  fetchAdvisingDoctors,
  requestServices,
  SERVICES_KEY,
  searchRequestable,
  type RequestOption,
} from '../api';

/** "Record doctor-advised services" (demo openRequest): sent to the main counter for billing. */
export function RequestServicesDialog({ onClose }: { onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [patient, setPatient] = useState<PatientRow | null>(null);
  const [picked, setPicked] = useState<RequestOption[]>([]);
  const [doctorId, setDoctorId] = useState<number | null>(null);
  const doctors = useQuery({
    queryKey: [...SERVICES_KEY, 'advising-doctors'],
    queryFn: ({ signal }) => fetchAdvisingDoctors(signal),
    staleTime: 300_000,
  });
  const [q, setQ] = useState('');
  const needle = useDebouncedValue(q.trim(), 200);
  const options = useQuery({
    queryKey: [...SERVICES_KEY, 'requestable', needle],
    queryFn: ({ signal }) => searchRequestable(needle, signal),
    staleTime: 60_000,
  });
  const send = useMutation({
    mutationFn: () => {
      if (!patient) throw new Error('Select the patient first.');
      if (!picked.length) throw new Error('Choose at least one service.');
      return requestServices({
        patientId: patient.id,
        doctorId,
        lines: picked.map((o) => ({ tariffId: o.id, qty: 1 })),
      });
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: SERVICES_KEY });
      toast('Sent to the main counter for billing.', 'success');
      onClose();
    },
  });
  const toggle = (o: RequestOption) => {
    setPicked((xs) =>
      xs.some((x) => x.id === o.id) ? xs.filter((x) => x.id !== o.id) : [...xs, o],
    );
  };
  return (
    <Modal
      title="Record doctor-advised services"
      subtitle="They are sent to the main counter for billing"
      size="md"
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="primary"
            busy={send.isPending}
            onClick={() => {
              send.mutate();
            }}
          >
            <Send aria-hidden="true" />
            Send for billing
          </Button>
        </>
      }
    >
      {send.error ? (
        <Alert tone="danger">{errorText(send.error, 'Could not send the request.')}</Alert>
      ) : null}
      <div className="field">
        <div className="small strong mb-1">Patient</div>
        {patient ? (
          <div className="row-between">
            <span>
              <strong>{patient.fullName}</strong>
              <span className="muted small"> · {patient.uhid}</span>
            </span>
            <Button
              variant="ghost"
              size="sm"
              onClick={() => {
                setPatient(null);
              }}
            >
              Change
            </Button>
          </div>
        ) : (
          <PatientPicker onPick={setPatient} />
        )}
      </div>
      <div className="field mt-1">
        <label htmlFor="svc-doctor">Doctor</label>
        <select
          id="svc-doctor"
          className="input"
          value={doctorId ?? ''}
          onChange={(e) => {
            setDoctorId(e.target.value ? Number(e.target.value) : null);
          }}
        >
          <option value="">Advising doctor</option>
          {doctors.data?.map((d) => (
            <option key={d.id} value={d.id}>
              {d.name} · {d.department}
            </option>
          ))}
        </select>
      </div>
      <div className="field mt-1">
        <label htmlFor="svc-find">Services</label>
        <input
          id="svc-find"
          className="input"
          type="search"
          placeholder="Type a service or test name…"
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
          }}
        />
        <div className="svc-pick mt-1">
          {[...picked, ...(options.data ?? []).filter((o) => !picked.some((p) => p.id === o.id))]
            .slice(0, 12)
            .map((o) => (
              <label className="check" key={o.id}>
                <input
                  type="checkbox"
                  checked={picked.some((p) => p.id === o.id)}
                  onChange={() => {
                    toggle(o);
                  }}
                />{' '}
                {o.name}{' '}
                <span className="muted small">
                  {categoryLabel(o.category)} · {formatRupees(o.rate)}
                </span>
              </label>
            ))}
        </div>
      </div>
    </Modal>
  );
}
