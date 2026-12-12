import type { LucideIcon } from 'lucide-react';
import { NavLink } from 'react-router';

export interface TabLink {
  to: string;
  label: string;
  icon?: LucideIcon;
  count?: number;
}

/** The demo's tabs(): a row of tabs, here as links so each tab has its own address. */
export function Tabs({ items, label }: { items: readonly TabLink[]; label: string }) {
  return (
    <nav className="tabs" aria-label={label}>
      {items.map(({ to, label: text, icon: Icon, count }) => (
        <NavLink
          key={to}
          to={to}
          end
          className={({ isActive }) => (isActive ? 'tab active' : 'tab')}
        >
          {Icon ? <Icon aria-hidden="true" /> : null}
          {text}
          {count === undefined ? null : <span className="tab-count">{count}</span>}
        </NavLink>
      ))}
    </nav>
  );
}
