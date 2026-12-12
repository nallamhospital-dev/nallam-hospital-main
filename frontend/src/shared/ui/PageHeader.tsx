import type { ReactNode } from 'react';
import { useLocation } from 'react-router';
import { bannerFor } from '@/shared/lib/banners';

interface PageHeaderProps {
  /** Most pages leave the title to the top bar, as the demo does. */
  title?: string;
  subtitle?: ReactNode;
  actions?: ReactNode;
}

/** The demo's page head, inside its module banner (wave, artwork, eyebrow) when the module has one. */
export function PageHeader({ title, subtitle, actions }: PageHeaderProps) {
  const banner = bannerFor(useLocation().pathname);
  const head = (
    <div className="page-head">
      <div>
        {title ? <h1>{title}</h1> : null}
        {subtitle ? <p className="muted">{subtitle}</p> : null}
      </div>
      {actions ? <div className="page-actions">{actions}</div> : null}
    </div>
  );
  if (!banner) return head;
  return (
    <section className="mod-banner">
      <svg
        className="hb-waves"
        viewBox="0 0 1440 160"
        preserveAspectRatio="none"
        aria-hidden="true"
      >
        <path d="M0,115 C380,155 760,25 1440,90 L1440,160 L0,160 Z" fill="#E3F2F3" opacity="0.55" />
        <path d="M0,136 C460,82 920,154 1440,42 L1440,160 L0,160 Z" fill="#D5ECEE" opacity="0.42" />
      </svg>
      <img className="mb-art" src={banner.art} alt="" aria-hidden="true" />
      <div className="mb-eyebrow">{banner.tag}</div>
      {head}
    </section>
  );
}
