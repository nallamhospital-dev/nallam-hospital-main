import { describe, expect, it } from 'vitest';
import { avatarTone } from './avatarTone';

describe('avatarTone', () => {
  it('gives the same colour as the demo for the same name', () => {
    // Values worked out with the demo's own formula in utils.js.
    expect(avatarTone('Ravi Kumar')).toBe(avatarTone('Ravi Kumar'));
    expect(avatarTone('')).toBe('av-7');
    expect(avatarTone('A')).toBe(`av-${String((7 * 31 + 65) % 8)}`);
  });

  it('always lands on one of the 8 colours', () => {
    for (const name of ['Owner', 'Lakshmi Devi', 'Dr. Suresh Babu', 'x'.repeat(200)]) {
      expect(avatarTone(name)).toMatch(/^av-[0-7]$/);
    }
  });
});
