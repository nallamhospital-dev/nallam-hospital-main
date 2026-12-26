import { ChevronRight, KeyRound, ShieldCheck, Smartphone, type LucideIcon } from 'lucide-react';
import { useEffect, useRef } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { formatDateTime, formatLongDate, hospitalHour } from '@/shared/lib/format';
import { Card } from '@/shared/ui/Card';
import { firstName, greeting, homeArtFor } from './homeArt';

interface Tile {
  to: string;
  icon: LucideIcon;
  title: string;
  description: string;
  tone: string;
}

/**
 * The demo's Home: greeting banner, task tiles, then the panels. Each module adds its tiles and
 * its "Today at a glance" numbers when it is built; Phase 1 has only the account tasks.
 */
export function HomePage() {
  const me = useCurrentUser().data;
  const toast = useToast();
  const navigate = useNavigate();
  const location = useLocation();
  const saved = (location.state as { saved?: string } | null)?.saved;

  const said = useRef<string>(undefined);

  // A message handed over by the page that sent the user here (e.g. "Password changed.").
  useEffect(() => {
    if (!saved) return;
    // The state is cleared after a moment; without this the message would be said twice.
    if (said.current === location.key) return;
    said.current = location.key;
    toast(saved, 'success');
    void navigate(location.pathname, { replace: true, state: null });
  }, [saved, toast, navigate, location.pathname, location.key]);

  if (!me) return null;
  const tiles: Tile[] = [];
  if (hasPermission(me, 'settings.manage')) {
    tiles.push({
      to: '/settings',
      icon: ShieldCheck,
      title: 'Settings',
      description: 'Hospital details, sign-in security and network access',
      tone: 'teal',
    });
  }
  tiles.push({
    to: '/profile/password',
    icon: KeyRound,
    title: 'Change password',
    description: 'Choose a new password for your account',
    tone: 'navy',
  });
  if (me.twoStepAvailable && !me.twoStepEnabled) {
    tiles.push({
      to: '/profile/two-step',
      icon: Smartphone,
      title: 'Two-step sign-in',
      description: 'Protect your account with a phone code',
      tone: 'amber',
    });
  }

  return (
    <>
      <section className="home-banner">
        <svg
          className="hb-waves"
          viewBox="0 0 1440 220"
          preserveAspectRatio="none"
          aria-hidden="true"
        >
          <path
            d="M0,150 C360,210 720,40 1440,120 L1440,220 L0,220 Z"
            fill="#E3F2F3"
            opacity="0.55"
          />
          <path
            d="M0,180 C440,110 880,210 1440,60 L1440,220 L0,220 Z"
            fill="#D5ECEE"
            opacity="0.45"
          />
        </svg>
        <img className="hb-art" src={homeArtFor(me.permissions)} alt="" aria-hidden="true" />
        <div className="home-hero">
          <div>
            <h1>
              {greeting(hospitalHour(me.serverTime))},{' '}
              {me.fullName === me.role.name ? me.fullName : firstName(me.fullName)}
            </h1>
            <p>
              {formatLongDate(me.serverTime)} · {me.role.name}
            </p>
          </div>
        </div>
      </section>
      <div className="home-dock">
        <div className={`task-grid n${String(tiles.length)}`}>
          {tiles.map((tile) => (
            <Link key={tile.to} className={`task-tile tone-${tile.tone}`} to={tile.to}>
              <span className="tt-icon">
                <tile.icon aria-hidden="true" />
              </span>
              <span className="tt-text">
                <strong>{tile.title}</strong>
                <small>{tile.description}</small>
              </span>
              <ChevronRight className="ic tt-arrow" aria-hidden="true" />
            </Link>
          ))}
        </div>
      </div>
      <h2 className="home-h">Your account</h2>
      <Card title="Last sign-in">
        {me.previousSignIn ? (
          <p className="muted">
            {formatDateTime(me.previousSignIn.at)} from {me.previousSignIn.ip}. If this was not you,
            change your password and tell the hospital administrator.
          </p>
        ) : (
          <p className="muted">This is your first sign-in.</p>
        )}
      </Card>
    </>
  );
}
