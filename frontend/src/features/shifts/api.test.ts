import { countTotal, toCount } from './api';

describe('cash counting', () => {
  it('adds up note × count', () => {
    expect(countTotal({ '500': 2, '100': 3, '1': 7 })).toBe(1307);
    expect(countTotal({})).toBe(0);
  });

  it('breaks an amount into the largest notes first, as the demo suggests the float', () => {
    expect(toCount(1000, [500, 200, 100, 50, 20, 10, 5, 2, 1])).toEqual({ '500': 2 });
    expect(toCount(1387, [500, 200, 100, 50, 20, 10, 5, 2, 1])).toEqual({
      '500': 2,
      '200': 1,
      '100': 1,
      '50': 1,
      '20': 1,
      '10': 1,
      '5': 1,
      '2': 1,
    });
  });
});
