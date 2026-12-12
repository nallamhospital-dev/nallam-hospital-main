import { formatRupees } from '@/shared/lib/format';
import type { ShiftSummary } from '../api';

const LABEL = { CASH: 'Cash', UPI: 'UPI', CARD: 'CARD', OTHER: 'Other' } as const;

/** The demo's modeTable(): collected, refunded and net per mode. */
export function ModeTable({ summary }: { summary: ShiftSummary }) {
  return (
    <table className="table dense">
      <thead>
        <tr>
          <th>Mode</th>
          <th className="ta-right">Collected</th>
          <th className="ta-right">Refunded</th>
          <th className="ta-right">Net</th>
        </tr>
      </thead>
      <tbody>
        {summary.byMode.map((m) => (
          <tr key={m.mode}>
            <td className="strong">{LABEL[m.mode]}</td>
            <td className="ta-right">{formatRupees(m.in)}</td>
            <td className="ta-right">{m.out ? `−${formatRupees(m.out)}` : '—'}</td>
            <td className="ta-right strong">{formatRupees(m.net)}</td>
          </tr>
        ))}
        <tr className="recon-total">
          <td>Total</td>
          <td className="ta-right">{formatRupees(summary.collected)}</td>
          <td className="ta-right">
            {summary.refunded ? `−${formatRupees(summary.refunded)}` : '—'}
          </td>
          <td className="ta-right">{formatRupees(summary.collected - summary.refunded)}</td>
        </tr>
      </tbody>
    </table>
  );
}
