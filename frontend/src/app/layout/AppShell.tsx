import { useEffect, useRef, useState } from 'react';
import { Outlet, useLocation } from 'react-router';
import { ClearTestStock } from '@/features/store/components/ClearTestStock';
import type { Me } from '@/shared/api/auth';
import { useBranding } from '@/shared/hooks/useBranding';
import { useLiveNotifications } from '@/shared/hooks/useNotifications';
import { usePageTitle } from './routeMeta';
import { Sidebar } from './Sidebar';
import { Topbar } from './Topbar';
import { usePreferences } from './usePreferences';

/** The demo's application shell: sidebar, top bar, and the page in `.view`. */
export function AppShell({ me }: { me: Me }) {
  const { sidebarCollapsed, toggleTheme, setSidebarCollapsed } = usePreferences(me);
  const [mobileOpen, setMobileOpen] = useState(false);
  const title = usePageTitle();
  const hospitalName = useBranding().name;
  const { pathname } = useLocation();
  const viewRef = useRef<HTMLElement>(null);
  useLiveNotifications();

  const staging = me.environment === 'STAGING';
  useEffect(() => {
    const page = title ? `${title} · ${hospitalName}` : hospitalName;
    document.title = staging ? `[Staging] ${page}` : page;
  }, [title, hospitalName, staging]);

  // A new page starts at the top, and keyboard users land in it, as in the demo.
  useEffect(() => {
    window.scrollTo(0, 0);
    viewRef.current?.focus({ preventScroll: true });
  }, [pathname]);

  useEffect(() => {
    document.body.classList.toggle('sb-mobile-open', mobileOpen);
    return () => {
      document.body.classList.remove('sb-mobile-open');
    };
  }, [mobileOpen]);

  const toggleThemeRef = useRef(toggleTheme);
  useEffect(() => {
    toggleThemeRef.current = toggleTheme;
  }, [toggleTheme]);
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.altKey && (e.key === 't' || e.key === 'T')) {
        e.preventDefault();
        toggleThemeRef.current();
      }
    };
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('keydown', onKey);
    };
  }, []);

  const closeMobile = () => {
    setMobileOpen(false);
  };

  return (
    <div className="shell">
      <Sidebar
        me={me}
        collapsed={sidebarCollapsed}
        onToggleCollapsed={() => {
          setSidebarCollapsed(!sidebarCollapsed);
        }}
        onNavigate={closeMobile}
      />
      <div className="sb-overlay" aria-hidden="true" onClick={closeMobile} />
      <div className="main">
        <Topbar
          me={me}
          title={title}
          onOpenMenu={() => {
            setMobileOpen(true);
          }}
          onToggleTheme={toggleTheme}
        />
        <main className="view" id="view" tabIndex={-1} ref={viewRef}>
          <Outlet />
        </main>
      </div>
      {staging && me.permissions.includes('grn.create') ? <ClearTestStock /> : null}
    </div>
  );
}
