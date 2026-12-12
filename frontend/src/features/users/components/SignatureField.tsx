import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { FilePicker } from '@/shared/ui/FilePicker';
import {
  removeSignature,
  signatureUrl,
  uploadSignature,
  USERS_KEY,
  type UserAccount,
} from '../api';
import { messageOf } from '../errors';

/** A signatory's signature image, printed on verified lab reports (K15 §1, 01-platform §4.10). */
export function SignatureField({ user }: { user: UserAccount }) {
  const [current, setCurrent] = useState(user);
  const queryClient = useQueryClient();
  const toast = useToast();
  const done = (next: UserAccount, message: string) => {
    setCurrent(next);
    void queryClient.invalidateQueries({ queryKey: USERS_KEY });
    toast(message, 'success');
  };
  const upload = useMutation({
    mutationFn: (file: File) => uploadSignature(user.id, file),
    onSuccess: (next) => {
      done(next, 'Signature saved.');
    },
  });
  const remove = useMutation({
    mutationFn: () => removeSignature(user.id),
    onSuccess: (next) => {
      done(next, 'Signature removed.');
    },
  });
  const error = upload.error ?? remove.error;

  return (
    <div className="field col-12">
      <label>Signature</label>
      <div className="logo-preview sign-preview">
        {current.hasSignature ? (
          <img src={signatureUrl(current)} alt={`Signature of ${current.fullName}`} />
        ) : (
          <span className="small muted">No signature yet</span>
        )}
      </div>
      <div className="row mt-1">
        <FilePicker
          label={current.hasSignature ? 'Replace signature' : 'Upload signature'}
          accept="image/png,image/jpeg"
          disabled={upload.isPending}
          onPick={(file) => {
            upload.mutate(file);
          }}
        />
        {current.hasSignature ? (
          <Button
            variant="ghost"
            size="sm"
            busy={remove.isPending}
            onClick={() => {
              remove.mutate();
            }}
          >
            Remove
          </Button>
        ) : null}
      </div>
      <span className="field-hint">PNG or JPG, on a white background.</span>
      {error ? <Alert tone="danger">{messageOf(error)}</Alert> : null}
    </div>
  );
}
