import { PanelLeftClose, PanelLeftOpen } from 'lucide-react';
import { Fragment } from 'react';
import { Link, useLocation } from 'react-router';
import type { Me } from '@/shared/api/auth';
import { useBranding } from '@/shared/hooks/useBranding';
import { initials } from '@/shared/lib/initials';
import { BrandMark } from '@/shared/ui/BrandMark';
import { activeItem, visibleNavigation } from './navigation';

interface SidebarProps {
  me: Me;
  collapsed: boolean;
  onToggleCollapsed: () => void;
  onNavigate: () => void;
}

/** The demo's sidebar: brand, menu by responsibility, signed-in user, collapse button. */
export function Sidebar({ me, collapsed, onToggleCollapsed, onNavigate }: SidebarProps) {
  const sections = visibleNavigation(me.permissions);
  const active = activeItem(sections, useLocation().pathname);
  const hospital = useBranding();
  const CollapseIcon = collapsed ? PanelLeftOpen : PanelLeftClose;
  return (
    <aside className="sidebar" aria-label="Main navigation">
      <div className="sb-brand">
        <Link to="/home" className="sb-brand-link" onClick={onNavigate}>
          <BrandMark size="sm" />
        </Link>
        <span className="sb-sub">{hospital.tagline}</span>
      </div>
      <nav className="sb-nav">
        {sections.map((section) => (
          <Fragment key={section.title ?? 'main'}>
            {section.title ? <div className="nav-section">{section.title}</div> : null}
            {section.items.map((item) => (
              <Link
                key={item.id}
                to={item.to}
                className={item.id === active ? 'nav-link active' : 'nav-link'}
                aria-current={item.id === active ? 'page' : undefined}
                title={item.label}
                onClick={onNavigate}
              >
                <item.icon aria-hidden="true" />
                <span className="nav-label">{item.label}</span>
              </Link>
            ))}
          </Fragment>
        ))}
      </nav>
      <div className="sb-foot">
        <div className="sb-user">
          <span className="avatar" aria-hidden="true">
            {initials(me.fullName)}
          </span>
          <div className="sb-user-txt">
            <strong>{me.fullName}</strong>
            <span>{me.role.name}</span>
          </div>
        </div>
        <button
          type="button"
          className="nav-link sb-collapse"
          title={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
          aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
          onClick={onToggleCollapsed}
        >
          <CollapseIcon aria-hidden="true" />
          <span className="nav-label">Collapse</span>
        </button>
      </div>
    </aside>
  );
}
