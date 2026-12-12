import type { ReactNode } from 'react';

export type ZoneIcon =
  | 'users'
  | 'settings'
  | 'shield'
  | 'lock'
  | 'patients'
  | 'opQueue'
  | 'alerts'
  | 'posCart'
  | 'analytics'
  | 'closing'
  | 'catalog'
  | 'medicines'
  | 'consumables'
  | 'general'
  | 'suppliers'
  | 'store'
  | 'cashNote'
  | 'upiScan'
  | 'inTransit'
  | 'requests';
export type ZoneTone = 'teal' | 'navy' | 'info' | 'ok' | 'warn' | 'danger' | 'neutral' | 'purple';

// The demo's own drawings (store-svg.js zoneSVG).
const ICONS: Record<ZoneIcon, ReactNode> = {
  cashNote: (
    <>
      <rect
        x="6"
        y="13"
        width="32"
        height="20"
        rx="3.5"
        fill="#E6F4F5"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <rect
        x="9.5"
        y="16.5"
        width="25"
        height="13"
        rx="2"
        fill="#FFFFFF"
        stroke="#0A7C86"
        strokeWidth="1.15"
      />
      <circle cx="22" cy="23" r="4.2" fill="#E6F4F5" stroke="#0A7C86" strokeWidth="1.25" />
      <path d="M13 21v4M31 21v4" stroke="#0F2C44" strokeWidth="1.4" strokeLinecap="round" />
    </>
  ),
  upiScan: (
    <>
      <rect
        x="13"
        y="6"
        width="18"
        height="32"
        rx="3.5"
        fill="#FFFFFF"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <rect
        x="16"
        y="11"
        width="12"
        height="19"
        rx="1.5"
        fill="#E6F4F5"
        stroke="#0A7C86"
        strokeWidth="1.1"
      />
      <path
        d="M19 20.5l2.2 2.2 4-4.2"
        fill="none"
        stroke="#0A7C86"
        strokeWidth="1.6"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <circle cx="22" cy="34" r="1.3" fill="#0F2C44" />
    </>
  ),
  inTransit: (
    <>
      <rect
        x="6"
        y="13"
        width="20"
        height="16"
        rx="3"
        fill="#E6F4F5"
        stroke="#0F2C44"
        strokeWidth="1.4"
      />
      <path
        d="M26 17h7l5 5.5V29H26V17Z"
        fill="#FFFFFF"
        stroke="#0F2C44"
        strokeWidth="1.4"
        strokeLinejoin="round"
      />
      <circle cx="14" cy="31.5" r="3.5" fill="#FFFFFF" stroke="#0A7C86" strokeWidth="1.5" />
      <circle cx="32" cy="31.5" r="3.5" fill="#FFFFFF" stroke="#0A7C86" strokeWidth="1.5" />
      <path d="M12 21h8" stroke="#0A7C86" strokeWidth="1.4" strokeLinecap="round" />
    </>
  ),
  requests: (
    <>
      <rect
        x="9"
        y="8"
        width="24"
        height="29"
        rx="4"
        fill="#FFFFFF"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <rect
        x="15"
        y="5.5"
        width="12"
        height="4.5"
        rx="1.5"
        fill="#0A7C86"
        stroke="#0F2C44"
        strokeWidth="1.1"
      />
      <path
        d="M14 17h13M14 22.5h10M14 28h7"
        stroke="#0F2C44"
        strokeWidth="1.35"
        strokeLinecap="round"
      />
      <circle cx="32" cy="30" r="6.5" fill="#E6F4F5" stroke="#0A7C86" strokeWidth="1.35" />
      <path
        d="M29.5 30h5M32.5 27.5 35 30l-2.5 2.5"
        fill="none"
        stroke="#0A7C86"
        strokeWidth="1.4"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </>
  ),
  catalog: (
    <>
      <rect
        x="8"
        y="9"
        width="28"
        height="26"
        rx="4"
        fill="#E6F4F5"
        stroke="#0A7C86"
        strokeWidth="1.5"
      />
      <rect x="13" y="15" width="18" height="4.5" rx="2" fill="#0F2C44" />
      <rect x="13" y="22.5" width="12" height="4.5" rx="2" fill="#0A7C86" />
      <circle cx="31" cy="25" r="4.5" fill="#FFFFFF" stroke="#0A7C86" strokeWidth="1.4" />
      <path
        d="M29.2 25l1.3 1.3 2.5-2.6"
        fill="none"
        stroke="#0A7C86"
        strokeWidth="1.3"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </>
  ),
  medicines: (
    <>
      <rect
        x="7"
        y="11"
        width="30"
        height="24"
        rx="4"
        fill="#FFFFFF"
        stroke="#0F2C44"
        strokeWidth="1.5"
      />
      <rect x="7" y="11" width="30" height="7" rx="3" fill="#0F2C44" />
      <circle cx="15" cy="26" r="4.2" fill="#E6F4F5" stroke="#0A7C86" strokeWidth="1.3" />
      <path d="M15 24v4M13 26h4" stroke="#0A7C86" strokeWidth="1.4" strokeLinecap="round" />
      <rect x="23" y="22.5" width="10" height="2.6" rx="1.2" fill="#0F2C44" />
      <rect x="23" y="27.5" width="7" height="2.6" rx="1.2" fill="#0A7C86" />
    </>
  ),
  consumables: (
    <>
      <rect
        x="8"
        y="8"
        width="28"
        height="28"
        rx="4.5"
        fill="#E6F4F5"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <line
        x1="8"
        y1="14"
        x2="36"
        y2="14"
        stroke="#0A7C86"
        strokeWidth="1.2"
        strokeDasharray="2.5 2"
      />
      <rect
        x="12"
        y="17.5"
        width="20"
        height="14.5"
        rx="2.5"
        fill="#FFFFFF"
        stroke="#0A7C86"
        strokeWidth="1.2"
      />
      <path d="M22 21v7.5M18.25 24.75h7.5" stroke="#0A7C86" strokeWidth="2" strokeLinecap="round" />
    </>
  ),
  general: (
    <>
      <rect
        x="7"
        y="14"
        width="30"
        height="21"
        rx="3.5"
        fill="#FFFFFF"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <rect x="5.5" y="10" width="33" height="5.5" rx="2" fill="#0F2C44" />
      <rect x="17" y="18.5" width="10" height="2.6" rx="1.2" fill="#0A7C86" />
      <rect
        x="12"
        y="24"
        width="20"
        height="7.5"
        rx="1.5"
        fill="#E6F4F5"
        stroke="#0A7C86"
        strokeWidth="1.1"
      />
      <path d="M15.5 27.8h8" stroke="#0F2C44" strokeWidth="1.3" strokeLinecap="round" />
    </>
  ),
  suppliers: (
    <>
      <rect
        x="7"
        y="10"
        width="22"
        height="22"
        rx="3.5"
        fill="#FFFFFF"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <path d="M13 17h10M13 22h7" stroke="#0A7C86" strokeWidth="1.4" strokeLinecap="round" />
      <path
        d="M29 18h6l4 4.5V32H29V18Z"
        fill="#E6F4F5"
        stroke="#0F2C44"
        strokeWidth="1.35"
        strokeLinejoin="round"
      />
      <circle cx="15" cy="34" r="3" fill="#0A7C86" />
      <circle cx="33" cy="34" r="3" fill="#0A7C86" />
    </>
  ),
  store: (
    <>
      <path
        d="M6 15 22 7l16 8v21a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V15Z"
        fill="#E0E7EF"
        stroke="#0F2C44"
        strokeWidth="1.5"
        strokeLinejoin="round"
      />
      <path d="M10 19h24v19H10z" fill="#FFFFFF" stroke="#0F2C44" strokeWidth="1.2" />
      <line x1="10" y1="28.5" x2="34" y2="28.5" stroke="#94A3B8" strokeWidth="1.2" />
      <rect
        x="13"
        y="21.5"
        width="7"
        height="5.5"
        rx="1"
        fill="#0A7C86"
        opacity="0.22"
        stroke="#0A7C86"
        strokeWidth="1.1"
      />
      <rect
        x="22"
        y="21.5"
        width="9"
        height="5.5"
        rx="1"
        fill="#0F2C44"
        opacity="0.16"
        stroke="#0F2C44"
        strokeWidth="1.1"
      />
      <rect
        x="13"
        y="30.5"
        width="9"
        height="6"
        rx="1"
        fill="#0F2C44"
        opacity="0.18"
        stroke="#0F2C44"
        strokeWidth="1.1"
      />
      <rect
        x="24"
        y="30.5"
        width="7"
        height="6"
        rx="1"
        fill="#0A7C86"
        opacity="0.85"
        stroke="#0F2C44"
        strokeWidth="1.1"
      />
    </>
  ),
  patients: (
    <>
      <rect
        x="6"
        y="9"
        width="32"
        height="26"
        rx="4.5"
        fill="#FFFFFF"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <circle cx="16" cy="20" r="4.2" fill="#E6F4F5" stroke="#0A7C86" strokeWidth="1.3" />
      <path
        d="M10.5 30c1-3.2 3-4.6 5.5-4.6s4.5 1.4 5.5 4.6"
        fill="none"
        stroke="#0A7C86"
        strokeWidth="1.4"
        strokeLinecap="round"
      />
      <path d="M24 18h9M24 23h7M24 28h5" stroke="#0F2C44" strokeWidth="1.4" strokeLinecap="round" />
    </>
  ),
  opQueue: (
    <>
      <rect
        x="8"
        y="8"
        width="28"
        height="28"
        rx="5"
        fill="#E6F4F5"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <path
        d="M14 13v7a6 6 0 0 0 12 0v-7"
        fill="none"
        stroke="#0F2C44"
        strokeWidth="1.5"
        strokeLinecap="round"
      />
      <path
        d="M20 26v3.5a3.5 3.5 0 0 0 7 0V24"
        fill="none"
        stroke="#0A7C86"
        strokeWidth="1.5"
        strokeLinecap="round"
      />
      <circle cx="29" cy="22" r="3" fill="#0A7C86" />
    </>
  ),
  alerts: (
    <>
      <path
        d="M22 8a9 9 0 0 0-9 9v7l-2.5 3.5h23L31 24v-7a9 9 0 0 0-9-9Z"
        fill="#FFF5E0"
        stroke="#0F2C44"
        strokeWidth="1.45"
        strokeLinejoin="round"
      />
      <path
        d="M19 31.5a3 3 0 0 0 6 0"
        fill="none"
        stroke="#A45A00"
        strokeWidth="1.6"
        strokeLinecap="round"
      />
      <circle cx="31" cy="12" r="4" fill="#C4281C" stroke="#FFFFFF" strokeWidth="1.3" />
    </>
  ),
  posCart: (
    <>
      <path
        d="M10 8h19l6 6v22a2.5 2.5 0 0 1-2.5 2.5h-22A2.5 2.5 0 0 1 8 36V10.5A2.5 2.5 0 0 1 10.5 8Z"
        fill="#FFFFFF"
        stroke="#0F2C44"
        strokeWidth="1.45"
        strokeLinejoin="round"
      />
      <path
        d="M29 8v6h6"
        fill="#E6F4F5"
        stroke="#0F2C44"
        strokeWidth="1.25"
        strokeLinejoin="round"
      />
      <circle cx="17" cy="21" r="4.2" fill="#E6F4F5" stroke="#0A7C86" strokeWidth="1.2" />
      <path d="M17 19v4M15 21h4" stroke="#0A7C86" strokeWidth="1.4" strokeLinecap="round" />
      <path
        d="M24 20h6M14 29h14M14 33h9"
        stroke="#0F2C44"
        strokeWidth="1.35"
        strokeLinecap="round"
      />
    </>
  ),
  analytics: (
    <>
      <rect
        x="7"
        y="9"
        width="30"
        height="26"
        rx="4"
        fill="#FFFFFF"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <rect x="12" y="23" width="4.5" height="7" rx="1" fill="#0A7C86" />
      <rect x="19.5" y="18" width="4.5" height="12" rx="1" fill="#0F2C44" />
      <rect x="27" y="14" width="4.5" height="16" rx="1" fill="#0A7C86" opacity=".75" />
    </>
  ),
  closing: (
    <>
      <path
        d="M15 19v-4a7 7 0 0 1 14 0v4"
        fill="none"
        stroke="#0F2C44"
        strokeWidth="1.7"
        strokeLinecap="round"
      />
      <rect
        x="10"
        y="19"
        width="24"
        height="18"
        rx="4"
        fill="#E6F4F5"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <circle cx="22" cy="27" r="2.6" fill="#0A7C86" />
      <path d="M22 29.5v3.5" stroke="#0A7C86" strokeWidth="1.7" strokeLinecap="round" />
    </>
  ),
  users: (
    <>
      <circle cx="18" cy="17" r="5" fill="#E6F4F5" stroke="#0F2C44" strokeWidth="1.45" />
      <path
        d="M9 32c1-5 4.2-7.5 9-7.5s8 2.5 9 7.5"
        fill="none"
        stroke="#0F2C44"
        strokeWidth="1.5"
        strokeLinecap="round"
      />
      <circle cx="31" cy="18" r="3.5" fill="#FFFFFF" stroke="#0A7C86" strokeWidth="1.3" />
      <path
        d="M35 31c-.6-3.2-2.4-5-5.2-5"
        fill="none"
        stroke="#0A7C86"
        strokeWidth="1.4"
        strokeLinecap="round"
      />
    </>
  ),
  settings: (
    <>
      <circle cx="22" cy="22" r="10" fill="#E6F4F5" stroke="#0F2C44" strokeWidth="1.45" />
      <circle cx="22" cy="22" r="4" fill="#FFFFFF" stroke="#0A7C86" strokeWidth="1.5" />
      <path
        d="M22 8v4M22 32v4M8 22h4M32 22h4M12.5 12.5l2.8 2.8M28.7 28.7l2.8 2.8M31.5 12.5l-2.8 2.8M15.3 28.7l-2.8 2.8"
        stroke="#0F2C44"
        strokeWidth="1.5"
        strokeLinecap="round"
      />
    </>
  ),
  shield: (
    <>
      <path
        d="M22 6 35 11v11c0 8.5-5.6 15.2-13 17-7.4-1.8-13-8.5-13-17V11L22 6Z"
        fill="#E6F4F5"
        stroke="#0F2C44"
        strokeWidth="1.45"
        strokeLinejoin="round"
      />
      <path d="M22 15v10M17 20h10" stroke="#0A7C86" strokeWidth="2" strokeLinecap="round" />
    </>
  ),
  lock: (
    <>
      <path
        d="M15 19v-4a7 7 0 0 1 14 0v4"
        fill="none"
        stroke="#0F2C44"
        strokeWidth="1.7"
        strokeLinecap="round"
      />
      <rect
        x="10"
        y="19"
        width="24"
        height="18"
        rx="4"
        fill="#E6F4F5"
        stroke="#0F2C44"
        strokeWidth="1.45"
      />
      <circle cx="22" cy="27" r="2.6" fill="#0A7C86" />
      <path d="M22 29.5v3.5" stroke="#0A7C86" strokeWidth="1.7" strokeLinecap="round" />
    </>
  ),
};

/** One overview card of the demo's `inv-zones` row: drawing, label, big value, small line. */
export function ZoneCard({
  icon,
  tone,
  label,
  value,
  sub,
  active,
  onSelect,
}: {
  icon: ZoneIcon;
  tone: ZoneTone;
  label: string;
  value: ReactNode;
  sub: string;
  /** With onSelect the card is a filter button, as the demo's type cards. */
  active?: boolean;
  onSelect?: () => void;
}) {
  const content = (
    <>
      <div className={`inv-zone-ic tone-${tone}`}>
        <svg className="inv-zone-svg" viewBox="0 0 44 44" width="44" height="44" aria-hidden="true">
          {ICONS[icon]}
        </svg>
      </div>
      <div className="inv-zone-body">
        <span className="inv-zone-lbl">{label}</span>
        <strong className="inv-zone-val">{value}</strong>
        <span className="inv-zone-sub">{sub}</span>
      </div>
    </>
  );
  return onSelect ? (
    <button
      type="button"
      className={active ? 'inv-zone-card active' : 'inv-zone-card'}
      aria-pressed={active ?? false}
      onClick={onSelect}
    >
      {content}
    </button>
  ) : (
    <div className="inv-zone-card static">{content}</div>
  );
}
