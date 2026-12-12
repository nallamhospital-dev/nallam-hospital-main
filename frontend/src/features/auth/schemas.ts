import { z } from 'zod';

/**
 * The server sends its own minimum (12 in production, lower on staging, D-026); the server also
 * checks common and reused passwords, so this only catches what can be checked on the screen.
 */
export function changePasswordSchema(minLength: number) {
  return z
    .object({
      currentPassword: z.string().min(1, 'Enter your current password.').max(128),
      newPassword: z
        .string()
        .min(minLength, `Use ${minLength} or more characters.`)
        .max(128, 'Use 128 characters or fewer.'),
      confirmPassword: z.string(),
    })
    .refine((v) => v.newPassword === v.confirmPassword, {
      path: ['confirmPassword'],
      error: 'The two new passwords do not match.',
    })
    .refine((v) => v.newPassword !== v.currentPassword, {
      path: ['newPassword'],
      error: 'Choose a password you have not used before.',
    });
}
export type ChangePassword = z.infer<ReturnType<typeof changePasswordSchema>>;
