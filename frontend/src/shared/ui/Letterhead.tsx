import type { ReactNode } from 'react';
import { useBranding } from '@/shared/hooks/useBranding';
import { Barcode } from './Barcode';

/** The demo's printed-document header (docs.js letterhead). */
export function Letterhead({ title, sub, code }: { title: string; sub?: string; code?: string }) {
  const hospital = useBranding();
  return (
    <header className="doc-head">
      <div className="doc-brand">
        <div className="doc-mark">{hospital.name.slice(0, 1)}</div>
        <div>
          <h2>{hospital.name}</h2>
          <p>{hospital.tagline || 'Multi-speciality Hospital'}</p>
          <p>{hospital.city}</p>
        </div>
      </div>
      <div className="doc-title">
        <strong>{title}</strong>
        {sub ? <span>{sub}</span> : null}
        {code ? (
          <div className="doc-code">
            <Barcode text={code} height={30} />
            <small className="mono">{code}</small>
          </div>
        ) : null}
      </div>
    </header>
  );
}

/** docs.js docMeta: label over value, four to a row. */
export function DocMeta({ pairs }: { pairs: readonly (readonly [string, ReactNode])[] }) {
  return (
    <div className="doc-meta">
      {pairs.map(([k, v]) => (
        <div key={k}>
          <span>{k}</span>
          <strong>{v ?? '—'}</strong>
        </div>
      ))}
    </div>
  );
}

/** docs.js signBlock: a line to sign on, the name, the role. */
export function SignBlock({ people }: { people: readonly (readonly [string, string])[] }) {
  return (
    <div className="doc-signs">
      {people.map(([role, name]) => (
        <div key={role}>
          <div className="sig-line" />
          <strong>{name}</strong>
          <span>{role}</span>
        </div>
      ))}
    </div>
  );
}
