import { CircleCheck, CircleX, Info, TriangleAlert, X } from 'lucide-react';
import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { ToastContext, type ToastType } from '@/shared/hooks/useToast';

interface ToastItem {
  id: number;
  type: ToastType;
  title: string;
  message: string;
  leaving: boolean;
}

const ICONS = { success: CircleCheck, error: CircleX, warning: TriangleAlert, info: Info };
const TITLES: Record<ToastType, string> = {
  success: 'Success',
  error: 'Please check',
  warning: 'Attention',
  info: 'Note',
};
// Same timings as the demo: errors stay longer so they can be read.
const SHOW_MS: Record<ToastType, number> = {
  success: 4200,
  info: 4200,
  warning: 4200,
  error: 7000,
};
const LEAVE_MS = 250;

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<ToastItem[]>([]);
  const nextId = useRef(1);
  const timers = useRef(new Set<ReturnType<typeof setTimeout>>());

  const later = useCallback((fn: () => void, ms: number) => {
    const timer = setTimeout(() => {
      timers.current.delete(timer);
      fn();
    }, ms);
    timers.current.add(timer);
  }, []);

  const dismiss = useCallback(
    (id: number) => {
      setToasts((all) => all.map((t) => (t.id === id ? { ...t, leaving: true } : t)));
      later(() => {
        setToasts((all) => all.filter((t) => t.id !== id));
      }, LEAVE_MS);
    },
    [later],
  );

  const show = useCallback(
    (message: string, type: ToastType = 'success', title?: string) => {
      const id = nextId.current++;
      setToasts((all) => [
        ...all,
        { id, type, message, title: title ?? TITLES[type], leaving: false },
      ]);
      later(() => {
        dismiss(id);
      }, SHOW_MS[type]);
    },
    [dismiss, later],
  );

  useEffect(() => {
    const pending = timers.current;
    return () => {
      pending.forEach(clearTimeout);
    };
  }, []);

  return (
    <ToastContext value={show}>
      {children}
      <div id="toasts" aria-live="polite">
        {toasts.map((t) => {
          const Icon = ICONS[t.type];
          return (
            <div
              key={t.id}
              className={`toast toast-${t.type}${t.leaving ? ' out' : ''}`}
              role={t.type === 'error' ? 'alert' : 'status'}
            >
              <Icon aria-hidden="true" />
              <div>
                <strong>{t.title}</strong>
                <p>{t.message}</p>
              </div>
              <button
                type="button"
                className="toast-x"
                aria-label="Dismiss"
                onClick={() => {
                  dismiss(t.id);
                }}
              >
                <X aria-hidden="true" />
              </button>
            </div>
          );
        })}
      </div>
    </ToastContext>
  );
}
