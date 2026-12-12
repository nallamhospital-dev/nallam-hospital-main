import logo from '@/assets/brand/nallam-logo.svg';
import mark from '@/assets/brand/nallam-mark.svg';
import { useBranding } from '@/shared/hooks/useBranding';

interface Props {
  size?: 'sm' | 'md' | 'lg';
  /**
   * `mark` for the navy panels: the logo mark on the demo's white badge, then the hospital name.
   * `full` for white backgrounds: the official logo with its own wordmark.
   */
  variant?: 'mark' | 'full';
}

/** The hospital's logo (D-038: it ships with the app; Settings no longer takes an upload). */
export function BrandMark({ size = 'md', variant = 'mark' }: Props) {
  const hospital = useBranding();
  if (variant === 'full') {
    return <img className={`brand-lockup brand-${size}`} src={logo} alt={hospital.name} />;
  }
  return (
    <div className={`brand-text brand-${size}`}>
      <span className="brand-badge brand-badge-logo">
        {/* The name follows as text, so a screen reader need not hear it twice. */}
        <img src={mark} alt="" />
      </span>
      <span className="brand-name">{hospital.name}</span>
    </div>
  );
}
