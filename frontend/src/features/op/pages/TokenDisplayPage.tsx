import { useQuery } from '@tanstack/react-query';
import { Monitor } from 'lucide-react';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchDisplay, OP_KEY } from '../api';

/**
 * The waiting-hall token screen (demo op.js display): now serving and the next few per doctor.
 * Only tokens and first names are shown, so the screen reveals nothing more than a call-out would.
 */
export function TokenDisplayPage() {
  const display = useQuery({
    queryKey: [...OP_KEY, 'display'],
    queryFn: ({ signal }) => fetchDisplay(signal),
    refetchInterval: 10_000,
  });
  if (!display.data) return <Spinner dark />;
  if (!display.data.length) return <EmptyState icon={Monitor} title="No doctors in OP right now" />;
  return (
    <div className="doc-board">
      {display.data.map((d) => (
        <div className="doc-card" key={d.doctorName}>
          <div className="doc-card-head">
            <div>
              <strong>{d.doctorName}</strong>
              <small>{d.room ? `Room ${d.room}` : ''}</small>
            </div>
          </div>
          <div className="token-issued">
            <div className="ti-label">Now serving</div>
            <div className="ti-token">{d.nowServing ?? '—'}</div>
            {d.nowName ? <div className="ti-sub">{d.nowName}</div> : null}
          </div>
          <div>
            <div className="muted small">Next</div>
            {d.next.length ? (
              d.next.map((t) => (
                <div className="next-row" key={t}>
                  <span className="mono">{t}</span>
                </div>
              ))
            ) : (
              <div className="next-row muted">No one waiting</div>
            )}
          </div>
        </div>
      ))}
    </div>
  );
}
