import { safeRedirect } from './safeRedirect';

describe('safeRedirect', () => {
  it.each([
    ['/home', '/home'],
    ['/pharmacy/bills?status=open', '/pharmacy/bills?status=open'],
    [null, '/home'],
    ['', '/home'],
    ['home', '/home'],
    ['//evil.example', '/home'],
    ['/\\evil.example', '/home'],
    ['https://evil.example', '/home'],
    ['/login', '/home'],
    ['/login?next=/x', '/home'],
  ])('%s → %s', (input, expected) => {
    expect(safeRedirect(input)).toBe(expected);
  });
});
