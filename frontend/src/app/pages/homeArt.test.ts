import { firstName, greeting, homeArtFor } from './homeArt';

describe('Home picture', () => {
  it('shows the hospital to the owner, the lab to lab staff', () => {
    expect(homeArtFor(['management.view', 'lab.work'])).toContain('hero-hospital');
    expect(homeArtFor(['lab.work'])).toContain('hero-lab');
    expect(homeArtFor(['op.consult'])).toContain('hero-clinical');
    expect(homeArtFor(['pharmacy.bill'])).toContain('hero-pharmacy');
    expect(homeArtFor([])).toContain('hero-hospital');
  });
});

describe('Home greeting', () => {
  it.each([
    [0, 'Good morning'],
    [11, 'Good morning'],
    [12, 'Good afternoon'],
    [16, 'Good afternoon'],
    [17, 'Good evening'],
    [23, 'Good evening'],
  ])('at %i h says %s', (hour, text) => {
    expect(greeting(hour)).toBe(text);
  });

  it('keeps "Dr." with the first name, as the demo does', () => {
    expect(firstName('Dr. Meenakshi Sundaram')).toBe('Dr. Meenakshi');
    expect(firstName('Priya Raman')).toBe('Priya');
  });
});
