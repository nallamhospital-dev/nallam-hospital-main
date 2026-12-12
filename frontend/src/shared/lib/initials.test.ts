import { initials } from './initials';

describe('initials', () => {
  it.each([
    ['Dr. Meenakshi Sundaram', 'MS'],
    ['Priya Raman', 'PR'],
    ['anitha', 'A'],
    ['  Arun   Prakash Kumar ', 'AP'],
    ['', '?'],
  ])('%s → %s', (name, expected) => {
    expect(initials(name)).toBe(expected);
  });
});
