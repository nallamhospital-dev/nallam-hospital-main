import { ageFromParts, ageToParts, daysFrom, daysTo } from './age';

describe('ages of a range', () => {
  it('leaves no gap between one range and the next', () => {
    expect(daysTo(12, 'y') + 1).toBe(daysFrom(13, 'y'));
    expect(daysTo(11, 'm') + 1).toBe(daysFrom(1, 'y'));
    expect(daysTo(29, 'd') + 1).toBe(daysFrom(30, 'd'));
  });

  it.each([
    [0, 'y'],
    [1, 'y'],
    [12, 'y'],
    [6, 'm'],
    [11, 'm'],
    [5, 'd'],
  ] as const)('shows %i %s again after saving', (v, unit) => {
    expect(ageFromParts(daysFrom(v, unit))).toEqual({ v, unit });
    if (v > 0) expect(ageToParts(daysTo(v, unit))).toEqual({ v, unit });
  });
});
