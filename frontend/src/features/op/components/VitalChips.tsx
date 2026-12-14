import { VITAL_FIELDS } from '../api';

/** Recorded vitals as the demo's small chips (clinical.css .vchip), BMI last. */
export function VitalChips({
  vitals,
  compact = false,
}: {
  vitals: Record<string, string>;
  compact?: boolean;
}) {
  const shown = [
    ...VITAL_FIELDS.filter(([k]) => vitals[k]).map(
      ([k, label, unit]) => [k, label, vitals[k] ?? '', unit] as const,
    ),
    ...(vitals['bmi'] ? [['bmi', 'BMI', vitals['bmi'], ''] as const] : []),
  ];
  if (!shown.length) return null;
  return (
    <div className={compact ? 'vchips compact' : 'vchips'}>
      {shown.map(([k, label, value, unit]) => (
        <span className="vchip" key={k}>
          <em>{label}</em>
          <strong>{value}</strong>
          {unit ? <em>{unit}</em> : null}
        </span>
      ))}
    </div>
  );
}
