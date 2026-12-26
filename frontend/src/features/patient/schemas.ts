import { z } from 'zod';
import type { Patient, PatientRequest } from './api';

const text = (max: number) =>
  z
    .string()
    .trim()
    .max(max, `Use at most ${String(max)} characters.`);

/** K04 §1, checked here for quick feedback and again on the server. */
export const patientSchema = z
  .object({
    fullName: z
      .string()
      .trim()
      .min(2, 'Enter the patient’s full name.')
      .max(100, 'Use at most 100 characters.'),
    gender: z.enum(['M', 'F', 'O', ''], { error: 'Select gender.' }),
    dob: z.string(),
    age: z.string().trim(),
    bloodGroup: z.string(),
    allergies: text(200),
    mobile: z
      .string()
      .trim()
      .regex(/^[6-9]\d{9}$/, { error: 'Enter a valid 10-digit mobile number.' }),
    altMobile: z
      .string()
      .trim()
      .regex(/^(\d{10})?$/, { error: 'Enter a valid 10-digit number.' }),
    email: z
      .string()
      .trim()
      .max(120, 'Use at most 120 characters.')
      .regex(/^([^\s@]+@[^\s@]+\.[^\s@]{2,})?$/, { error: 'Enter a valid email address.' }),
    guardianName: text(100),
    address: text(200),
    city: text(60),
    pincode: z
      .string()
      .trim()
      .regex(/^(\d{6})?$/, { error: 'Pincode must be 6 digits.' }),
    whatsappConsent: z.boolean(),
  })
  .superRefine((v, ctx) => {
    if (!v.gender) ctx.addIssue({ code: 'custom', path: ['gender'], message: 'Select gender.' });
    const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' }).format(new Date());
    if (!v.dob && !v.age) {
      ctx.addIssue({ code: 'custom', path: ['age'], message: 'Enter date of birth or age.' });
    } else if (v.dob && v.dob > today) {
      ctx.addIssue({
        code: 'custom',
        path: ['age'],
        message: 'Date of birth cannot be in the future.',
      });
    } else if (!v.dob && !/^(\d{1,3})$/.test(v.age)) {
      ctx.addIssue({ code: 'custom', path: ['age'], message: 'Enter a valid age (0–120).' });
    } else if (!v.dob && Number(v.age) > 120) {
      ctx.addIssue({ code: 'custom', path: ['age'], message: 'Enter a valid age (0–120).' });
    }
  });

export type PatientForm = z.input<typeof patientSchema>;

export const emptyPatient: PatientForm = {
  fullName: '',
  gender: '',
  dob: '',
  age: '',
  bloodGroup: '',
  allergies: '',
  mobile: '',
  altMobile: '',
  email: '',
  guardianName: '',
  address: '',
  city: 'Denkanikottai',
  pincode: '635107',
  whatsappConsent: true,
};

export function formOf(p: Patient): PatientForm {
  return {
    fullName: p.fullName,
    gender: p.gender,
    dob: p.dobEstimated ? '' : p.dob,
    age: p.dobEstimated ? String(p.ageYears) : '',
    bloodGroup: p.bloodGroup ?? '',
    allergies: p.allergies ?? '',
    mobile: p.mobile,
    altMobile: p.altMobile ?? '',
    email: p.email ?? '',
    guardianName: p.guardianName ?? '',
    address: p.address ?? '',
    city: p.city ?? '',
    pincode: p.pincode ?? '',
    whatsappConsent: p.whatsappConsent,
  };
}

export function requestOf(f: PatientForm): PatientRequest {
  return {
    fullName: f.fullName.trim(),
    gender: f.gender === '' ? 'O' : f.gender,
    dob: f.dob || null,
    age: f.dob || !f.age.trim() ? null : Number(f.age),
    mobile: f.mobile.trim(),
    altMobile: f.altMobile.trim(),
    email: f.email.trim(),
    address: f.address.trim(),
    city: f.city.trim(),
    pincode: f.pincode.trim(),
    guardianName: f.guardianName.trim(),
    bloodGroup: f.bloodGroup,
    allergies: f.allergies.trim(),
    whatsappConsent: f.whatsappConsent,
  };
}
