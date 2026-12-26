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
import { useEffect, type ReactNode } from 'react';
import buildingDesktop from '@/assets/brand/nallam-building.webp';
import buildingMobile from '@/assets/brand/nallam-building-sm.webp';
import signInLogo from '@/assets/brand/nallam-logo-signin.png';
import { useBranding } from '@/shared/hooks/useBranding';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { BrandMark } from '@/shared/ui/BrandMark';
import '../auth.css';

const MODULES = [
  { icon: UsersRound, name: 'Patient Care', detail: 'OP & IP' },
  { icon: ReceiptText, name: 'Billing & Accounts', detail: null },
  { icon: FlaskConical, name: 'Laboratory', detail: 'Lab / LIMS' },
  { icon: Pill, name: 'Pharmacy', detail: 'Inventory' },
  { icon: BedDouble, name: 'Admissions & Beds', detail: null },
  { icon: ChartColumn, name: 'Reports & Analytics', detail: null },
] as const;

/**
 * Vector sweeping curve backdrop separating the sunlit hospital scene from the clean floating
 * sign-in card on desktop viewports.
 */
function LoginWaveBackdrop() {
  return (
    <svg
      className="login-wave"
      viewBox="0 0 640 1000"
      preserveAspectRatio="none"
      aria-hidden="true"
    >
      <defs>
        <linearGradient id="login-mist-grad" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="#f8fcfe" />
          <stop offset="55%" stopColor="#f0f9fc" />
          <stop offset="100%" stopColor="#e3f5fa" />
        </linearGradient>
        <linearGradient id="login-ribbon-top" x1="0" y1="0" x2="1" y2="0.8">
          <stop offset="0%" stopColor="#daf3f9" stopOpacity="0.82" />
          <stop offset="100%" stopColor="#c4eaf4" stopOpacity="0.92" />
        </linearGradient>
        <linearGradient id="login-ribbon-mid" x1="0.2" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="#eaf8fc" stopOpacity="0.92" />
          <stop offset="100%" stopColor="#d6eff7" stopOpacity="0.72" />
        </linearGradient>
      </defs>
      {/* Soft frosted outer halo edge */}
      <path
        d="M 118 0 C 32 240, 14 540, 6 1000 L 640 1000 L 640 0 Z"
        fill="rgba(255, 255, 255, 0.42)"
      />
      {/* Crisp main light surface */}
      <path
        d="M 142 0 C 56 245, 36 545, 26 1000 L 640 1000 L 640 0 Z"
        fill="url(#login-mist-grad)"
      />
      {/* Layered soft aqua waves behind the card */}
      <path d="M 225 0 C 175 200, 310 375, 640 505 L 640 0 Z" fill="url(#login-ribbon-mid)" />
      <path d="M 325 0 C 275 165, 415 310, 640 410 L 640 0 Z" fill="url(#login-ribbon-top)" />
      <path
        d="M 640 650 C 475 760, 395 895, 305 1000 L 640 1000 Z"
        fill="#d6eff7"
        fillOpacity="0.72"
      />
    </svg>
  );
}

/**
 * The sign-in page (D-042): the hospital's own building behind the brand panel on the left,
 * a smooth curved light backdrop and elevated card on the right.
 */
export function AuthLayout({ children }: { children: ReactNode }) {
  const hospital = useBranding();
  useEffect(() => {
    document.title = `Sign in · ${hospital.name}`;
  }, [hospital.name]);
  return (
    <div className="login login-photo">
      <div className="login-scene" aria-hidden="true">
        <picture className="login-scene-pic">
          <source media="(max-width: 1024px)" srcSet={buildingMobile} />
          <img className="login-scene-img" src={buildingDesktop} alt="" loading="eager" />
        </picture>
        <div className="login-scene-scrim" />
      </div>
      <aside className="login-brand">
        <div className="login-brand-top">
          <BrandMark size="lg" />
        </div>
        <div className="login-hero">
          <h1>{hospital.name}</h1>
          <p className="login-hero-sub">{hospital.bannerTitle}</p>
          <span className="login-hero-rule" aria-hidden="true" />
          <p className="login-hero-desc">{hospital.bannerSubtitle}</p>
          <ul className="login-modules">
            {MODULES.map(({ icon: Icon, name, detail }) => (
              <li key={name}>
                <span className="login-module-ic">
                  <Icon strokeWidth={1.75} aria-hidden="true" />
                </span>
                <span className="login-module-txt">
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
      <main className="login-main">
        <LoginWaveBackdrop />
        <div className="login-card-wrap">{children}</div>
      </main>
    </div>
  );
}

/**
 * One centred card: on its own for the steps a new account must finish before the app opens, or
 * inside the app's page area when a signed-in user opens it from the menu.
 */
export function AuthCardPage({ title, children }: { title: string; children: ReactNode }) {
  const inApp = useCurrentUser().data?.stage === 'FULL';
  const hospital = useBranding();
  useEffect(() => {
    // Inside the app the shell names the tab.
    if (!inApp) document.title = `${title} · ${hospital.name}`;
  }, [inApp, title, hospital.name]);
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
  const hospital = useBranding();
  return (
    <div className="login-mobile-brand">
      <img className="brand-lockup" src={signInLogo} alt={hospital.name} />
    </div>
  );
}
