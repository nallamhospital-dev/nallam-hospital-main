import { FlaskConical, Receipt, ShieldCheck } from 'lucide-react';
import type { ReactNode } from 'react';
import { BrandMark } from '@/shared/ui/BrandMark';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useBranding } from '@/shared/hooks/useBranding';
import '../auth.css';

/** The prototype's two-panel sign-in page: navy brand panel on the left, the card on the right. */
export function AuthLayout({ children }: { children: ReactNode }) {
  const year = new Date().getFullYear();
  const hospital = useBranding();
  return (
    <div className="login">
      <aside className="login-brand">
        <div className="login-pattern" aria-hidden="true" />
        <div className="login-brand-top">
          <BrandMark size="lg" />
        </div>
        <div className="login-hero">
          <h1>{hospital.bannerTitle}</h1>
          <p>{hospital.bannerSubtitle}</p>
          <ul className="login-points">
            <li>
              <Receipt aria-hidden="true" />
              <div>
                <strong>One billing desk</strong>
                <span>Lab, services, packages and pharmacy — paid before anything is done</span>
              </div>
            </li>
            <li>
              <FlaskConical aria-hidden="true" />
              <div>
                <strong>Lab to records</strong>
                <span>Barcoded samples, verified reports, discharge summaries</span>
              </div>
            </li>
            <li>
              <ShieldCheck aria-hidden="true" />
              <div>
                <strong>Nothing leaks</strong>
                <span>Stock, kits, services and cash tally every shift</span>
              </div>
            </li>
          </ul>
        </div>
        <div className="login-foot">
          <span>
            {hospital.name} · {hospital.city}
          </span>
          <span>© {year}</span>
        </div>
      </aside>
      <main className="login-main">
        {children}
        <p className="login-copy">{hospital.name} · Hospital Management System</p>
      </main>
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

export function MobileBrand() {
  return (
    <div className="login-mobile-brand">
      <BrandMark variant="full" />
    </div>
  );
}
