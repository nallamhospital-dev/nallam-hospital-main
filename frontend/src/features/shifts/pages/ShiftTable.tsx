import { useNavigate } from 'react-router';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { Badge, type BadgeTone } from '@/shared/ui/Badge';
import { COUNTER_LABEL, SHIFT_LABEL, timeOf, type ShiftRow, type ShiftStatus } from '../api';

const TONE: Record<ShiftStatus, BadgeTone> = {
  OPEN: 'info',
  HANDOVER_PENDING: 'warning',
  HANDED_OVER: 'neutral',
  CLOSED: 'neutral',
  VERIFIED: 'success',
};

/** The demo's histCols(): one row per shift; a click opens its report. */
export function ShiftTable({ rows, showCashier }: { rows: ShiftRow[]; showCashier: boolean }) {
  const navigate = useNavigate();
  return (
    <div className="table-scroll">
      <table className="table">
        <thead>
          <tr>
            <th>Started</th>
            {showCashier ? <th>Cashier</th> : null}
            <th className="ta-right">Opening</th>
            <th className="ta-right">Expected cash</th>
            <th className="ta-right">Counted</th>
            <th className="ta-right">Difference</th>
            <th>Handed to</th>
            <th>Status</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((s) => (
            <tr
              key={s.id}
              className="clickable"
              tabIndex={0}
              onClick={() => {
                void navigate(`/shifts/${String(s.id)}`);
              }}
              onKeyDown={(e) => {
                if (e.key === 'Enter') void navigate(`/shifts/${String(s.id)}`);
              }}
            >
              <td>
                {formatDateTime(s.startedAt)}
                <div className="cell-sub">
                  {s.slotName} · {COUNTER_LABEL[s.counter]}
                </div>
              </td>
              {showCashier ? <td>{s.userName}</td> : null}
              <td className="ta-right">{formatRupees(s.openingFloat)}</td>
              <td className="ta-right">
                {s.expectedCash == null ? '—' : formatRupees(s.expectedCash)}
              </td>
              <td className="ta-right">
                {s.countedCash == null ? '—' : formatRupees(s.countedCash)}
              </td>
              <td className="ta-right">
                {s.difference == null ? (
                  '—'
                ) : (
                  <strong className={s.difference ? 'text-danger' : 'text-success'}>
                    {s.difference > 0 ? '+' : ''}
                    {formatRupees(s.difference)}
                  </strong>
                )}
              </td>
              <td>
                {s.handoverToName ?? '—'}
                {s.handoverAcceptedAt ? (
                  <div className="cell-sub">accepted {timeOf(s.handoverAcceptedAt)}</div>
                ) : null}
              </td>
              <td>
                <Badge tone={TONE[s.status]}>{SHIFT_LABEL[s.status]}</Badge>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
