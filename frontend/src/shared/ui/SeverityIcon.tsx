import { Bell, CircleCheck, Info, OctagonAlert, TriangleAlert } from 'lucide-react';
import type { Severity } from '@/shared/api/notifications';

const ICONS = {
  success: CircleCheck,
  critical: OctagonAlert,
  warning: TriangleAlert,
  info: Info,
} as const;

/** The demo's np-ic square: one icon and tint per severity. */
export function SeverityIcon({ severity }: { severity: Severity }) {
  const Icon = (ICONS as Partial<Record<string, typeof Bell>>)[severity] ?? Bell;
  return (
    <span className={`np-ic sev-${severity}`} aria-hidden="true">
      <Icon />
    </span>
  );
}
