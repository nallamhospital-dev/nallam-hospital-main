import {
  BedDouble,
  ChartColumn,
  FlaskConical,
  LockKeyhole,
  Pill,
  ReceiptText,
  ShieldCheck,
  UsersRound,
} from 'lucide-react';
import type { ReactNode } from 'react';
import { BrandMark } from '@/shared/ui/BrandMark';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useBranding } from '@/shared/hooks/useBranding';
import '../auth.css';

import signInLogo from '@/assets/brand/nallam-logo-signin.png';

const MODULES = [
  { icon: UsersRound, name: 'Patient Care', detail: 'OP & IP' },
  { icon: ReceiptText, name: 'Billing & Accounts', detail: null },
  { icon: FlaskConical, name: 'Laboratory', detail: 'Lab / LIMS' },
  { icon: Pill, name: 'Pharmacy', detail: 'Inventory' },
  { icon: BedDouble, name: 'Admissions & Beds', detail: null },
  { icon: ChartColumn, name: 'Reports & Analytics', detail: null },
] as const;

/**
 * The sign-in page (D-042, the owner's design): the hospital's own building behind the brand panel
 * on the left, the card on the right.
 */
export function AuthLayout({ children }: { children: ReactNode }) {
  const hospital = useBranding();
  return (
    <div className="login login-photo">
      <aside className="login-brand">
        <div className="login-brand-top">
          <BrandMark size="lg" />
        </div>
        <div className="login-hero">
          <h1>{hospital.name}</h1>
          <p className="login-hero-sub">{hospital.bannerTitle}</p>
          <span className="login-hero-rule" aria-hidden="true" />
          <p>{hospital.bannerSubtitle}</p>
          <ul className="login-modules">
            {MODULES.map(({ icon: Icon, name, detail }) => (
              <li key={name}>
                <span className="login-module-ic">
                  <Icon aria-hidden="true" />
                </span>
                <span>
                  {name}
                  {detail ? <small>({detail})</small> : null}
                </span>
              </li>
            ))}
          </ul>
        </div>
        <p className="login-foot">
          <ShieldCheck aria-hidden="true" /> Secure • Reliable • {hospital.city}
        </p>
      </aside>
      <main className="login-main">{children}</main>
    </div>
  );
}

/**
 * One centred card: on its own for the steps a new account must finish before the app opens, or
 * inside the app's page area when a signed-in user opens it from the menu.
 */
export function AuthCardPage({ children }: { children: ReactNode }) {
  const inApp = useCurrentUser().data?.stage === 'FULL';
  const hospital = useBranding();
  if (inApp) return <div className="login-main login-main-inapp">{children}</div>;
  return (
    <main className="login-main login-main-full">
      {children}
      <p className="login-copy">{hospital.name} · Hospital Management System</p>
    </main>
  );
}

/** The bottom of each sign-in card: the staff-only notice and the system's name. */
export function SignInCardFoot() {
  const hospital = useBranding();
  return (
    <>
      <p className="login-secure">
        <LockKeyhole aria-hidden="true" /> Authorised hospital staff only. All activity is recorded.
      </p>
      <p className="login-card-copy">{hospital.name} · Hospital Management System</p>
    </>
  );
}

export function MobileBrand() {
  return (
    <div className="login-mobile-brand">
      <img className="brand-lockup" src={signInLogo} alt="Nallam Hospital" />
    </div>
  );
}
