import clinicalArt from '@/assets/art/hero-clinical.jpg';
import hospitalArt from '@/assets/art/hero-hospital.jpg';
import labArt from '@/assets/art/hero-lab.jpg';
import pharmacyArt from '@/assets/art/hero-pharmacy.jpg';

/**
 * The demo picks the Home picture by role; roles are now made by the Super Admin (D-027), so the
 * picture follows the work the user's responsibilities point to.
 */
export function homeArtFor(permissions: readonly string[]): string {
  const held = new Set(permissions);
  // Whoever oversees the whole hospital sees the hospital, even though they may do every job.
  if (held.has('management.view')) return hospitalArt;
  if (held.has('lab.work')) return labArt;
  if (held.has('op.consult') || held.has('ip.round') || held.has('ip.nursing')) return clinicalArt;
  if (held.has('pharmacy.bill') || held.has('grn.create')) return pharmacyArt;
  return hospitalArt;
}

export function greeting(hour: number): string {
  if (hour < 12) return 'Good morning';
  if (hour < 17) return 'Good afternoon';
  return 'Good evening';
}

/** "Dr. Meenakshi Sundaram" → "Dr. Meenakshi"; "Priya Raman" → "Priya" (as the demo). */
export function firstName(fullName: string): string {
  const parts = fullName.split(' ');
  return (fullName.startsWith('Dr') ? parts.slice(0, 2) : parts.slice(0, 1)).join(' ');
}
