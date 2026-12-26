import type { LucideIcon } from 'lucide-react';
import { useId, useState, type ReactNode } from 'react';
import { Button } from './Button';
import { Modal } from './Modal';

interface ConfirmDialogProps {
  title: string;
  message: ReactNode;
  confirmLabel?: string;
  /** For questions about cancelling, where a button that only says "Cancel" could mean either. */
  cancelLabel?: string;
  tone?: 'primary' | 'danger';
  icon?: LucideIcon;
  /** Dangerous actions (cancel, reject, reverse) must ask for a reason (docs/ai/11). */
  reasonLabel?: string;
  busy?: boolean;
  error?: string | undefined;
  onConfirm: (reason: string) => void;
  onCancel: () => void;
}

/** The demo's confirmDialog(): message with an icon, optional required reason, Cancel / Confirm. */
export function ConfirmDialog({
  title,
  message,
  confirmLabel = 'Confirm',
  cancelLabel = 'Cancel',
  tone = 'primary',
  icon: Icon,
  reasonLabel,
  busy = false,
  error,
  onConfirm,
  onCancel,
}: ConfirmDialogProps) {
  const reasonId = useId();
  const [reason, setReason] = useState('');
  const [missing, setMissing] = useState(false);

  const confirm = () => {
    if (reasonLabel && !reason.trim()) {
      setMissing(true);
      return;
    }
    onConfirm(reason.trim());
  };

  return (
    <Modal
      title={title}
      size="sm"
      onClose={onCancel}
      footer={
        <>
          <Button variant="secondary" onClick={onCancel}>
            {cancelLabel}
          </Button>
          <Button variant={tone} busy={busy} onClick={confirm}>
            {confirmLabel}
          </Button>
        </>
      }
    >
      <div className={`confirm ${tone}`}>
        {Icon ? (
          <div className="confirm-ic">
            <Icon aria-hidden="true" />
          </div>
        ) : null}
        <div className="confirm-msg">{message}</div>
      </div>
      {error ? (
        <div className="alert alert-danger mt-2" role="alert">
          {error}
        </div>
      ) : null}
      {reasonLabel ? (
        <div className={missing ? 'field mt-2 has-error' : 'field mt-2'}>
          <label htmlFor={reasonId}>
            {reasonLabel} <span className="req">*</span>
          </label>
          <textarea
            id={reasonId}
            className="input"
            rows={3}
            maxLength={500}
            value={reason}
            aria-invalid={missing || undefined}
            onChange={(e) => {
              setReason(e.target.value);
              setMissing(false);
            }}
          />
          {missing ? (
            <div className="field-error">Please provide a {reasonLabel.toLowerCase()}.</div>
          ) : null}
        </div>
      ) : null}
    </Modal>
  );
}
