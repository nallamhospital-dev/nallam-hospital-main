import { Printer } from 'lucide-react';
import { useBranding } from '@/shared/hooks/useBranding';
import { Barcode } from '@/shared/ui/Barcode';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import { showMobile, type Patient } from '../api';

/** The demo's printCard(): name, Patient ID barcode, "bring this card on every visit" (K04 §5). */
export function PatientCardModal({ patient, onClose }: { patient: Patient; onClose: () => void }) {
  const hospital = useBranding();
  const print = () => {
    document.body.classList.add('printing-card');
    window.setTimeout(() => {
      window.print();
      document.body.classList.remove('printing-card');
    }, 200);
  };
  return (
    <Modal
      title="Patient card"
      size="md"
      onClose={onClose}
      footer={
        <>
          <Button variant="primary" onClick={print}>
            <Printer aria-hidden="true" />
            Print
          </Button>
          <Button onClick={onClose}>Close</Button>
        </>
      }
    >
      <div className="pt-card-wrap">
        <div className="pt-card">
          <div className="pt-card-top">
            <strong>{hospital.name}</strong>
            <span>{hospital.city}</span>
          </div>
          <div className="pt-card-name">{patient.fullName}</div>
          <div className="pt-card-meta">
            {patient.ageYears} y · {patient.gender} · {showMobile(patient.mobile)}
            {patient.bloodGroup ? ` · ${patient.bloodGroup}` : ''}
          </div>
          <div className="pt-card-bar">
            <Barcode text={patient.uhid} height={34} />
          </div>
          <div className="pt-card-id">{patient.uhid}</div>
          <div className="pt-card-foot">Please bring this card on every visit</div>
        </div>
      </div>
    </Modal>
  );
}
