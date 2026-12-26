export type AgeUnit = 'd' | 'm' | 'y';

const start = (v: number, unit: AgeUnit) =>
  unit === 'd' ? v : unit === 'm' ? Math.round((v * 365) / 12) : v * 365;

/** The first day of life that is this old. */
export const daysFrom = (v: number, unit: AgeUnit) => start(v, unit);

/**
 * The last day a patient still has this age: "to 12 years" lasts until the 13th birthday, so a
 * child of 12½ never falls between "1–12 years" and "from 13 years".
 */
export const daysTo = (v: number, unit: AgeUnit) => start(v + 1, unit) - 1;

const parts = (days: number, back: (v: number, unit: AgeUnit) => number) => {
  for (const unit of ['y', 'm'] as const) {
    const near = Math.round(days / (unit === 'y' ? 365 : 365 / 12));
    for (const v of [near, near - 1])
      if (v > 0 && (unit === 'y' || v < 24) && back(v, unit) === days) return { v, unit };
  }
  return null;
};

export const ageFromParts = (days: number): { v: number; unit: AgeUnit } =>
  days === 0 ? { v: 0, unit: 'y' } : (parts(days, daysFrom) ?? { v: days, unit: 'd' });

export const ageToParts = (days: number): { v: number; unit: AgeUnit } =>
  parts(days, daysTo) ?? { v: days, unit: 'd' };
