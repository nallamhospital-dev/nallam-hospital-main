import {
  formatDate,
  formatDateTime,
  formatLongDate,
  formatPhone,
  formatRupees,
  hospitalHour,
} from './format';

describe('formatRupees', () => {
  it.each([
    ['1234.5', '₹1,234.50'],
    ['123456', '₹1,23,456.00'],
    ['0', '₹0.00'],
    ['10000000.05', '₹1,00,00,000.05'],
  ] as const)('formats %s as %s with Indian grouping', (input, expected) => {
    expect(formatRupees(input)).toBe(expected);
  });

  it('does not lose paise on large decimal strings', () => {
    expect(formatRupees('987654321.99')).toBe('₹98,76,54,321.99');
  });
});

describe('formatDate', () => {
  it('formats an ISO date as the hospital calendar day', () => {
    expect(formatDate('2026-12-06')).toBe('06 Dec 2026');
  });

  it('shows a UTC instant on its IST day', () => {
    expect(formatDate('2026-12-05T20:00:00Z')).toBe('06 Dec 2026');
  });

  it('refuses text that is not a date', () => {
    expect(() => formatDate('yesterday')).toThrow(RangeError);
  });
});

describe('formatDateTime', () => {
  it('formats in IST with a 24-hour clock', () => {
    expect(formatDateTime('2026-12-06T04:45:00Z')).toBe('06 Dec 2026, 10:15');
  });
});

describe('formatPhone', () => {
  it.each([
    ['9843120011', '+91 98431 20011'],
    ['+91 98431-20011', '+91 98431 20011'],
    ['919843120011', '+91 98431 20011'],
    [' 04344 22222 ', '04344 22222'],
  ])('formats %s', (input, expected) => {
    expect(formatPhone(input)).toBe(expected);
  });
});

describe('hospital-time helpers', () => {
  it('reads the hour in India, whatever the browser zone', () => {
    expect(hospitalHour('2026-12-11T13:30:00Z')).toBe(19);
    expect(hospitalHour('2026-12-11T18:45:00Z')).toBe(0);
  });

  it('writes the long Home date line', () => {
    expect(formatLongDate('2026-12-11T06:00:00Z')).toBe('Friday, 11 December 2026');
  });
});
