import { z } from 'zod';

const optional = (max: number) =>
  z
    .string()
    .trim()
    .max(max, `Use at most ${String(max)} characters.`);

const details = {
  fullName: z
    .string()
    .trim()
    .min(1, 'Enter the full name.')
    .max(100, 'Use at most 100 characters.'),
  phone: optional(20),
  roleId: z.string().min(1, 'Choose a role.'),
  designation: optional(60),
  qualification: optional(100),
  councilRegNo: optional(40),
  signatory: z.boolean(),
};

/** P-12: a lab signatory needs both details that print on the report. */
function signatoryDetails(
  v: { signatory: boolean; qualification: string; councilRegNo: string },
  ctx: z.RefinementCtx,
) {
  if (!v.signatory) return;
  if (!v.qualification) {
    ctx.addIssue({
      code: 'custom',
      path: ['qualification'],
      message: 'Needed for a lab signatory.',
    });
  }
  if (!v.councilRegNo) {
    ctx.addIssue({
      code: 'custom',
      path: ['councilRegNo'],
      message: 'Needed for a lab signatory.',
    });
  }
}

export const editUserSchema = z.object(details).superRefine(signatoryDetails);

export const newUserSchema = (minLength: number) =>
  z
    .object({
      ...details,
      username: z
        .string()
        .trim()
        .regex(
          /^[a-z][a-z0-9._]{2,19}$/,
          '3 to 20 small letters, digits, dot or underscore, starting with a letter.',
        ),
      temporaryPassword: z
        .string()
        .min(minLength, `Use at least ${String(minLength)} characters.`)
        .max(128, 'Use at most 128 characters.'),
      confirm: z.string(),
    })
    .superRefine((v, ctx) => {
      signatoryDetails(v, ctx);
      if (v.confirm !== v.temporaryPassword) {
        ctx.addIssue({ code: 'custom', path: ['confirm'], message: 'The passwords do not match.' });
      }
    });

export type EditUserForm = z.infer<typeof editUserSchema>;
export type NewUserForm = z.infer<ReturnType<typeof newUserSchema>>;

export const resetPasswordSchema = (minLength: number) =>
  z
    .object({
      temporaryPassword: z
        .string()
        .min(minLength, `Use at least ${String(minLength)} characters.`)
        .max(128, 'Use at most 128 characters.'),
      confirm: z.string(),
    })
    .refine((v) => v.confirm === v.temporaryPassword, {
      path: ['confirm'],
      error: 'The passwords do not match.',
    });

export type ResetPasswordForm = z.infer<ReturnType<typeof resetPasswordSchema>>;

export const roleSchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, 'Enter a name for the role.')
    .max(60, 'Use at most 60 characters.'),
  description: z.string().trim().max(255, 'Use at most 255 characters.'),
  needsTwoStep: z.boolean(),
  responsibilities: z.array(z.string()).min(1, 'Tick at least one responsibility.'),
});

export type RoleForm = z.infer<typeof roleSchema>;
