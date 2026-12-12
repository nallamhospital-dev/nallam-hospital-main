import { code128Modules, code128Widths } from './code128';

describe('code128Widths', () => {
  it('encodes a Patient ID with start B, check symbol and stop', () => {
    const widths = code128Widths('NH-UH-026101');
    expect(widths.startsWith('211214')).toBe(true);
    expect(widths.endsWith('2331112')).toBe(true);
    // start + 12 characters + check, 6 modules each, plus the 7-wide stop
    expect(widths.length).toBe(14 * 6 + 7);
    expect(code128Modules('NH-UH-026101').reduce((s, w) => s + w, 0)).toBe(14 * 11 + 13);
  });

  it('refuses characters outside set B', () => {
    expect(() => code128Widths('é')).toThrow();
  });
});
