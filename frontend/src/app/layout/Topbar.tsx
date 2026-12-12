import { Menu, Moon, Sun } from 'lucide-react';
import type { Me } from '@/shared/api/auth';
import { Badge } from '@/shared/ui/Badge';
import { GlobalSearch } from './GlobalSearch';
import { NotificationBell } from './NotificationBell';
import { ProfileMenu } from './ProfileMenu';

interface TopbarProps {
  me: Me;
  title: string;
  onOpenMenu: () => void;
  onToggleTheme: () => void;
}

/** The demo's top bar: page title, search, light/dark switch, bell, profile menu. */
export function Topbar({ me, title, onOpenMenu, onToggleTheme }: TopbarProps) {
  return (
    <header className="topbar">
      <button
        type="button"
        className="icon-btn mobile-only"
        aria-label="Open menu"
        onClick={onOpenMenu}
      >
        <Menu aria-hidden="true" />
      </button>
      <div className="tb-title">
        <div className="tb-h">{title}</div>
      </div>
      {me.environment === 'STAGING' ? (
        <span title="Test system: easy sign-in, test data only. Not for real patients.">
          <Badge tone="warning">Staging</Badge>
        </span>
      ) : null}
      <GlobalSearch permissions={me.permissions} />
      <div className="tb-right">
        <button
          type="button"
          className="icon-btn theme-btn"
          aria-label="Switch light / dark theme"
          title="Light / dark (Alt+T)"
          onClick={onToggleTheme}
        >
          <span className="t-moon">
            <Moon aria-hidden="true" />
          </span>
          <span className="t-sun">
            <Sun aria-hidden="true" />
          </span>
        </button>
        <NotificationBell />
        <ProfileMenu me={me} />
      </div>
    </header>
  );
}
