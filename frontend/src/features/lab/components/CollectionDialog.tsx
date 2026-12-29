import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, CheckCircle2, Printer, ScanBarcode, TriangleAlert } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import { Spinner } from '@/shared/ui/Spinner';
import { CONTAINER } from '../api';
import { collectTube, fetchDeskVisit, LAB_DESK_KEY } from '../desk';
import { Tube } from './Tube';

const clock = (at: string) =>
  new Date(at).toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' });

/**
 * Sample collection (demo lab/collect.js): confirm the patient, stick the labels in front of
 * them, scan each tube. A label of another patient is refused by the server (wrong-patient check).
 */
export function CollectionDialog({ visitId, onClose }: { visitId: number; onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [scan, setScan] = useState('');
  const input = useRef<HTMLInputElement>(null);
  const visit = useQuery({
    queryKey: [...LAB_DESK_KEY, 'visit', visitId],
    queryFn: ({ signal }) => fetchDeskVisit(visitId, signal),
  });
  const collect = useMutation({
    mutationFn: (code: string) => collectTube(visitId, code),
    onSuccess: (v, code) => {
      queryClient.setQueryData([...LAB_DESK_KEY, 'visit', visitId], v);
      void queryClient.invalidateQueries({ queryKey: [...LAB_DESK_KEY, 'worklist'] });
      if (v.tubes.every((t) => t.collectedAt)) {
        toast('All tubes collected. Send them to the lab.', 'success');
        onClose();
      } else {
        toast(`${code.trim()} collected.`, 'success');
      }
    },
    onError: (e) => {
      toast(errorText(e, 'Could not collect the tube.'), 'error');
    },
  });
  useEffect(() => {
    input.current?.focus();
  }, [visit.data?.id]);

  const v = visit.data;
  const done = v ? v.tubes.filter((t) => t.collectedAt).length : 0;
  const all = v ? done === v.tubes.length : false;
  return (
    <Modal
      title="Collect sample"
      subtitle={v ? `SID ${v.sid}` : undefined}
      onClose={onClose}
      footer={
        <Button variant="primary" onClick={onClose}>
          {all ? 'All collected — done' : 'Done for now'}
        </Button>
      }
    >
      {!v ? (
        <Spinner />
      ) : (
        <div className="lc">
          <div className="lc-patient">
            <span className="lx-avatar">
              {v.patient.name
                .split(' ')
                .map((x) => x[0])
                .slice(0, 2)
                .join('')}
            </span>
            <div>
              <strong>{v.patient.name}</strong>
              <small>
                {[v.patient.ageText, v.patient.gender].filter(Boolean).join(' / ')} ·{' '}
                <span className="mono">{v.patient.uhid}</span>
                {v.point === 'CASUALTY' ? ' · Casualty' : ` · Token ${v.token}`}
              </small>
            </div>
          </div>
          {v.patient.allergies ? (
            <div className="lx-note danger">
              <TriangleAlert size={14} aria-hidden />
              Allergy: {v.patient.allergies}
            </div>
          ) : null}
          <ol className="lc-how">
            <li>
              <b>1</b>Ask the patient&apos;s name. It must match the name above.
            </li>
            <li>
              <b>2</b>Print the labels and stick one on each tube{' '}
              <strong>in front of the patient</strong>.
            </li>
            <li>
              <b>3</b>Scan each tube after collection, or press <em>Collected</em>.
            </li>
          </ol>
          <div className="lc-actions">
            <Button
              variant="secondary"
              onClick={() => window.open(`/lab/visits/${v.id}/labels`, '_blank')}
            >
              <Printer size={15} aria-hidden />
              Print labels
            </Button>
            <div className="input-icon grow">
              <ScanBarcode size={15} aria-hidden />
              <input
                ref={input}
                className="input"
                aria-label="Scan the tube label"
                placeholder="Scan the tube label here"
                value={scan}
                onChange={(e) => {
                  setScan(e.target.value);
                }}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && scan.trim()) {
                    collect.mutate(scan);
                    setScan('');
                  }
                }}
              />
            </div>
          </div>
          <div className="lc-prog">
            <progress
              className="lc-bar"
              value={done}
              max={Math.max(1, v.tubes.length)}
              aria-label="Tubes collected"
            />
            <span>
              <strong>
                {done} of {v.tubes.length}
              </strong>{' '}
              tube{v.tubes.length > 1 ? 's' : ''} collected
            </span>
          </div>
          <div className="lc-tubes">
            {v.tubes.map((t) => (
              <div className={`lc-tube ${t.collectedAt ? 'ok' : ''}`} key={t.code}>
                <Tube container={t.container} />
                <div className="lc-tube-main">
                  <strong>{CONTAINER[t.container].name}</strong>
                  <small>{t.sampleType}</small>
                  <span className="mono">{t.code}</span>
                  <em>{t.tests.join(', ')}</em>
                </div>
                {t.collectedAt ? (
                  <span className="lc-done">
                    <CheckCircle2 size={15} aria-hidden />
                    Collected {clock(t.collectedAt)}
                  </span>
                ) : (
                  <Button
                    variant="secondary"
                    size="sm"
                    disabled={collect.isPending}
                    onClick={() => {
                      collect.mutate(t.code);
                    }}
                  >
                    <Check size={14} aria-hidden />
                    Collected
                  </Button>
                )}
              </div>
            ))}
          </div>
        </div>
      )}
    </Modal>
  );
}
