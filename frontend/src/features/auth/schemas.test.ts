import { changePasswordSchema } from './schemas';

const valid = {
  currentPassword: 'Temporary-Pass-2026',
  newPassword: 'Godavari-Delta-Rain-77',
  confirmPassword: 'Godavari-Delta-Rain-77',
};

function firstError(input: typeof valid) {
  const result = changePasswordSchema(12).safeParse(input);
  return result.success ? undefined : result.error.issues[0];
}

describe('changePasswordSchema', () => {
  it('accepts a long new password typed twice', () => {
    expect(firstError(valid)).toBeUndefined();
  });

  it.each([
    [{ ...valid, currentPassword: '' }, 'currentPassword', 'Enter your current password.'],
    [
      { ...valid, newPassword: 'short-pass1', confirmPassword: 'short-pass1' },
      'newPassword',
      'Use 12 or more characters.',
    ],
    [
      { ...valid, confirmPassword: 'Godavari-Delta-Rain-78' },
      'confirmPassword',
      'The two new passwords do not match.',
    ],
    [
      { ...valid, newPassword: valid.currentPassword, confirmPassword: valid.currentPassword },
      'newPassword',
      'Choose a password you have not used before.',
    ],
  ])('refuses %j', (input, field, message) => {
    const issue = firstError(input);
    expect(issue?.path).toEqual([field]);
    expect(issue?.message).toBe(message);
  });

  it('uses the shorter staging minimum when the server sends it', () => {
    const staging = changePasswordSchema(6);
    expect(
      staging.safeParse({
        currentPassword: 'x',
        newPassword: 'demo123',
        confirmPassword: 'demo123',
      }).success,
    ).toBe(true);
    expect(
      staging.safeParse({ currentPassword: 'x', newPassword: 'demo1', confirmPassword: 'demo1' })
        .success,
    ).toBe(false);
  });
});
