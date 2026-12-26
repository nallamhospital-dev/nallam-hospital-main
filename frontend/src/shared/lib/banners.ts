import alertsArt from '@/assets/art/mod-alerts.svg';
import clinicalArt from '@/assets/art/hero-clinical.jpg';
import labArt from '@/assets/art/hero-lab.jpg';
import pharmacyArt from '@/assets/art/hero-pharmacy.jpg';
import opQueueArt from '@/assets/art/mod-op-queue.jpg';
import analyticsArt from '@/assets/art/mod-analytics.svg';
import inventoryArt from '@/assets/art/mod-inventory.jpg';
import labelsArt from '@/assets/art/mod-labels.svg';
import patientsArt from '@/assets/art/mod-patients.jpg';
import setupArt from '@/assets/art/mod-setup.svg';
import shiftsArt from '@/assets/art/mod-shifts.svg';

/**
 * The demo's module banners (reference/prototype/assets/js/module-banners.js): artwork and a small
 * heading above each module's page header. Each module adds its row when its pages are built.
 */
export interface BannerSpec {
  art: string;
  tag: string;
}

const BANNERS: readonly (readonly [RegExp, BannerSpec | null])[] = [
  [/^\/home$/, null],
  [/^\/patients/, { art: patientsArt, tag: 'Patient Registry' }],
  [/^\/(labels|medicines)/, { art: labelsArt, tag: 'Catalogue & Labels' }],
  [
    /^\/(grn|inventory|batches|stock-count|transfers|adjustments|movements|suppliers|store\/stock)/,
    { art: inventoryArt, tag: 'Central Store & Stock' },
  ],
  [/^\/(shifts|receipts)/, { art: shiftsArt, tag: 'Shifts & Closing' }],
  [/^\/billing/, { art: shiftsArt, tag: 'Central Billing' }],
  [/^\/lab/, { art: labArt, tag: 'Laboratory' }],
  [/^\/op\/display/, null],
  [/^\/op\/(queue|visits)/, { art: opQueueArt, tag: 'Outpatient Consultation' }],
  [/^\/op/, { art: clinicalArt, tag: 'Outpatient Desk' }],
  [/^\/pharmacy\/insights/, { art: analyticsArt, tag: 'Sales Insights' }],
  [/^\/pharmacy/, { art: pharmacyArt, tag: 'Pharmacy Desk' }],
  [/^\/(management|reports|dashboard)/, { art: analyticsArt, tag: 'Executive Insights' }],
  [/^\/(alerts|approvals)/, { art: alertsArt, tag: 'Attention & Approvals' }],
  [
    /^\/(setup|settings|users|roles|clinical\/masters|audit|profile|help)/,
    { art: setupArt, tag: 'Hospital Configuration' },
  ],
];

export function bannerFor(path: string): BannerSpec | null {
  for (const [pattern, spec] of BANNERS) if (pattern.test(path)) return spec;
  return null;
}
