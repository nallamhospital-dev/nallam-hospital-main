import { TriangleAlert } from 'lucide-react';
import type { UnsavedGuard } from '../hooks/useUnsavedGuard';
import { ConfirmDialog } from './ConfirmDialog';

export function LeaveDialog({ guard, message }: { guard: UnsavedGuard; message: string }) {
  const { blocker } = guard;
  if (blocker.state !== 'blocked') return null;
  return (
    <ConfirmDialog
      title="Leave without saving?"
      icon={TriangleAlert}
      tone="danger"
      message={message}
      confirmLabel="Leave"
      cancelLabel="Stay here"
      onConfirm={() => {
        blocker.proceed();
      }}
      onCancel={() => {
        blocker.reset();
      }}
    />
  );
}
