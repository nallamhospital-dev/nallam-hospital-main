import { BedDouble, List, Stethoscope } from 'lucide-react';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Tabs, type TabLink } from '@/shared/ui/Tabs';
import { BedsTab } from '../components/BedsTab';
import { DoctorsTab } from '../components/DoctorsTab';
import { TariffTab } from '../components/TariffTab';

export type ClinicalTab = 'doctors' | 'tariff' | 'beds';

const TABS: readonly TabLink[] = [
  { to: '/clinical/masters', label: 'Doctors', icon: Stethoscope },
  { to: '/clinical/masters/tariff', label: 'Service tariff', icon: List },
  { to: '/clinical/masters/beds', label: 'Wards & beds', icon: BedDouble },
];

const SUBTITLE =
  'Masters used by OP and IP: who consults and for how much, what each service costs, and the beds. Every change is recorded in the audit log.';

/** Doctors, Beds & Tariff (demo clinical-masters.js); the Rules & payers tab waits for OP/IP. */
export function ClinicalMastersPage({ tab }: { tab: ClinicalTab }) {
  return (
    <>
      <PageHeader subtitle={SUBTITLE} />
      <section className="inv-workbench card">
        <Tabs items={TABS} label="Masters" />
        <div className="card-body">
          {tab === 'doctors' ? <DoctorsTab /> : tab === 'tariff' ? <TariffTab /> : <BedsTab />}
        </div>
      </section>
    </>
  );
}
