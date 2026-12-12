import { createContext, useContext } from 'react';

export type ToastType = 'success' | 'error' | 'warning' | 'info';

export type ShowToast = (message: string, type?: ToastType, title?: string) => void;

export const ToastContext = createContext<ShowToast | null>(null);

/** The demo's toast(): a short message in the corner ("Saved", the document number, …). */
export function useToast(): ShowToast {
  const show = useContext(ToastContext);
  if (!show) throw new Error('useToast must be used inside <ToastProvider>');
  return show;
}
