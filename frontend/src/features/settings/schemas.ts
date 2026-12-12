import { z } from 'zod';

/** Same limits as the server's SettingKey, so most mistakes show before saving. */
export const hospitalSchema = z.object({
  name: z.string().trim().min(1, { error: 'Enter the hospital name.' }).max(100),
  city: z.string().trim().max(100),
  tagline: z.string().trim().max(120),
  bannerTitle: z.string().trim().max(80),
  bannerSubtitle: z.string().trim().max(255),
  address: z.string().trim().max(255),
  phone: z
    .string()
    .trim()
    .max(20)
    .regex(/^[+0-9 ()-]*$/, { error: 'Digits, spaces, +, ( ) and - only.' }),
  gstin: z
    .string()
    .trim()
    .toUpperCase()
    .regex(/^([0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z])?$/, {
      error: 'A GSTIN has 15 characters, e.g. 33ABCDE1234F1Z5.',
    }),
  drugLicence: z.string().trim().max(100),
  establishmentRegNo: z.string().trim().max(60),
});

export type HospitalForm = z.infer<typeof hospitalSchema>;
export type HospitalKey = keyof HospitalForm;

/** The server's setting key for each form field (01-platform §16). */
export const settingKeyOf = (field: HospitalKey) => `hospital.${field}`;

export const networkSchema = z.object({
  label: z.string().trim().min(1, { error: 'Give the connection a name.' }).max(100),
  address: z
    .string()
    .trim()
    .min(1, { error: 'Enter the IP address or range.' })
    .max(64)
    .regex(/^[0-9A-Fa-f:.]+(\/\d{1,3})?$/, {
      error: 'Use an address like 117.193.52.40 or a range like 49.204.118.0/24.',
    }),
});

export type NetworkForm = z.infer<typeof networkSchema>;
