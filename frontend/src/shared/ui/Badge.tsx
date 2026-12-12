import type { ReactNode } from 'react';

export type BadgeTone = 'success' | 'warning' | 'danger' | 'info' | 'purple' | 'muted' | 'neutral';

// The demo's own small status glyphs (components.js BADGE_SVG), so badges read the same in print.
const GLYPHS: Record<BadgeTone, ReactNode> = {
  success: (
    <>
      <circle cx="8" cy="8" r="6.5" fill="none" stroke="currentColor" strokeWidth="1.5" />
      <path
        d="M5.2 8.2 7 10l3.8-4"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.6"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </>
  ),
  warning: (
    <>
      <path
        d="M8 2.2 14.2 13H1.8L8 2.2Z"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.45"
        strokeLinejoin="round"
      />
      <path
        d="M8 6.3v3.3M8 11.4v.4"
        stroke="currentColor"
        strokeWidth="1.5"
        strokeLinecap="round"
      />
    </>
  ),
  danger: (
    <>
      <circle cx="8" cy="8" r="6.5" fill="none" stroke="currentColor" strokeWidth="1.5" />
      <path
        d="M5.8 5.8l4.4 4.4M10.2 5.8l-4.4 4.4"
        stroke="currentColor"
        strokeWidth="1.5"
        strokeLinecap="round"
      />
    </>
  ),
  info: (
    <>
      <circle cx="8" cy="8" r="6.5" fill="none" stroke="currentColor" strokeWidth="1.5" />
      <path d="M8 7.3v3.8M8 5.1v.4" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
    </>
  ),
  purple: (
    <>
      <circle cx="8" cy="8" r="6.5" fill="none" stroke="currentColor" strokeWidth="1.5" />
      <path
        d="M8 4.6v3.7l2.3 1.4"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.5"
        strokeLinecap="round"
      />
    </>
  ),
  muted: (
    <>
      <circle cx="8" cy="8" r="6.5" fill="none" stroke="currentColor" strokeWidth="1.5" />
      <path d="M5.3 8h5.4" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" />
    </>
  ),
  neutral: <circle cx="8" cy="8" r="5.5" fill="none" stroke="currentColor" strokeWidth="1.5" />,
};

/** Status badge: plain words, colour only for meaning (docs/ai/11). */
export function Badge({ tone, children }: { tone: BadgeTone; children: ReactNode }) {
  return (
    <span className={`badge badge-${tone}`}>
      <svg className="bd-ic" viewBox="0 0 16 16" width="12" height="12" aria-hidden="true">
        {GLYPHS[tone]}
      </svg>
      <span>{children}</span>
    </span>
  );
}

/** The demo's small `.tag` (e.g. "You", "Lab signatory"). */
export function Tag({ tone, children }: { tone: BadgeTone; children: ReactNode }) {
  return <span className={`tag tag-${tone}`}>{children}</span>;
}
