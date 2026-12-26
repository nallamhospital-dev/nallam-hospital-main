import {
  ClipboardPlus,
  Clock,
  FlaskConical,
  HeartPulse,
  Syringe,
  Wind,
  type LucideIcon,
} from 'lucide-react';
import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { formatDateTime, formatRelative } from '@/shared/lib/format';
import { Badge } from '@/shared/ui/Badge';
import type { ServiceItem } from '../api';

const LOOK: Record<string, { cls: string; icon: LucideIcon }> = {
  INVESTIGATION: { cls: 'cat-ecg', icon: HeartPulse },
  PROCEDURE: { cls: 'cat-injection', icon: Syringe },
  NURSING_SERVICE: { cls: 'cat-nebulization', icon: Wind },
  LAB: { cls: 'cat-lab', icon: FlaskConical },
};

const lookOf = (category: string) => LOOK[category] ?? { cls: 'cat-other', icon: ClipboardPlus };

/** One line of the demo's work list (service-counter.js): what, who, why it is or is not ready. */
export function ServiceRow({ item, action }: { item: ServiceItem; action?: ReactNode }) {
  const { data: me } = useCurrentUser();
  const canOpenBill = ['hbill.view', 'billing.view'].some((c) => hasPermission(me, c));
  const look = lookOf(item.category);
  const Icon = look.icon;
  return (
    <div className="work-row">
      <div className={`wr-ic ${look.cls}`}>
        <Icon aria-hidden="true" />
      </div>
      <div className="wr-main">
        <strong>{item.name}</strong>
        <span>
          {item.patientName} · <span className="mono">{item.patientUhid}</span> ·{' '}
          {item.patientGender}/{item.patientAge ?? '—'}
        </span>
        <small>
          {item.doctor ?? 'No doctor'} ·{' '}
          {item.billId !== null && item.billNo ? (
            <>
              bill{' '}
              {canOpenBill ? (
                <Link className="mono" to={`/billing/bills/${String(item.billId)}`}>
                  {item.billNo}
                </Link>
              ) : (
                <span className="mono">{item.billNo}</span>
              )}
            </>
          ) : (
            <>
              requested {formatRelative(item.orderedAt)} by {item.orderedBy}
            </>
          )}
          {item.status === 'COMPLETED' && item.completedAt ? (
            <>
              {' '}
              · done by {item.completedBy} {formatDateTime(item.completedAt)}
              {item.notes ? ` — ${item.notes}` : ''}
            </>
          ) : null}
        </small>
      </div>
      <div className="wr-meta">
        <Badge tone={item.accessTone}>{item.access}</Badge>
        <small className="muted">
          <Clock className="ic-inline" aria-hidden="true" /> {formatRelative(item.orderedAt)}
        </small>
      </div>
      <div className="wr-act">{action}</div>
    </div>
  );
}
