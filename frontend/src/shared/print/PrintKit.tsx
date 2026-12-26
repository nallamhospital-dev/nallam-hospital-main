import type { ReactNode } from 'react';
import logo from '@/assets/brand/nallam-logo.svg';
import { printMoney as money } from './printMoney';
import { usePrintProfile } from './printProfile';

/*
  The one layout every printed bill and receipt uses (docs/design/bill-prints, D-044). Change a
  piece here and every document follows; wording and hospital details come from Settings.
*/

/**
 * One A4 sheet. `full` keeps the whole page (doctors write on the OP sheet); bills end where their
 * text ends, so a short one fits half a page. Only `.pk-print` is printed; the app around it is hidden by
 * print.css.
 */
export function PrintSheet({ children, full = false }: { children: ReactNode; full?: boolean }) {
  return <article className={full ? 'pk-sheet pk-full' : 'pk-sheet'}>{children}</article>;
}

export function PrintHeader({ title, unit, copy }: { title: string; unit: string; copy?: string }) {
  const p = usePrintProfile();
  return (
    <header className="pk-hd">
      <img src={logo} alt={p.name} />
      <div className="pk-ttl">
        {copy ? <div className="pk-copy">{copy}</div> : null}
        <h1>{title}</h1>
        <div className="pk-unit">
          {p.name} — {unit}
        </div>
        {p.address ? <div className="pk-addr">{p.address}</div> : null}
      </div>
    </header>
  );
}

/** Two columns of "Label : value", patient on the left, the document on the right. */
export function PrintFacts({
  left,
  right,
}: {
  left: readonly (readonly [string, ReactNode])[];
  right: readonly (readonly [string, ReactNode])[];
}) {
  const col = (rows: readonly (readonly [string, ReactNode])[]) => (
    <dl className="pk-kv">
      {rows.map(([k, v]) => (
        <div key={k}>
          <dt>{k}</dt>
          <dd>{v}</dd>
        </div>
      ))}
    </dl>
  );
  return (
    <div className="pk-facts">
      {col(left)}
      {col(right)}
    </div>
  );
}

export interface PrintLine {
  key: string;
  name: ReactNode;
  code?: string;
  qty: number | string;
  rate: number;
  amount: number;
}

/** Items under underlined group headings, each group closed by its own total (as the templates). */
export function PrintItems({
  groups,
}: {
  groups: readonly { name: string; lines: PrintLine[] }[];
}) {
  return (
    <table className="pk-items">
      <thead>
        <tr>
          <th />
          <th>Particulars</th>
          <th>Code</th>
          <th className="r">Qty</th>
          <th className="r">Unit Rate</th>
          <th className="r">Amount (Rs)</th>
        </tr>
      </thead>
      {groups.map((g) => (
        <tbody key={g.name}>
          <tr className="pk-grp">
            <td />
            <td colSpan={5}>{g.name}</td>
          </tr>
          {g.lines.map((l, i) => (
            <tr key={l.key}>
              <td>{i + 1}.</td>
              <td>{l.name}</td>
              <td>{l.code ?? ''}</td>
              <td className="r">{l.qty}</td>
              <td className="r">{money(l.rate)}</td>
              <td className="r">{money(l.amount)}</td>
            </tr>
          ))}
          <tr className="pk-grp-total">
            <td colSpan={5} className="pk-lbl">
              Total
            </td>
            <td className="amt">{money(g.lines.reduce((t, l) => t + l.amount, 0))}</td>
          </tr>
        </tbody>
      ))}
    </table>
  );
}

/** Notes on the left, right-aligned totals; the last total is printed large. */
export function PrintTotals({
  notes,
  totals,
}: {
  notes: ReactNode;
  totals: readonly (readonly [string, number | string])[];
}) {
  return (
    <div className="pk-sum">
      <div className="pk-notes">{notes}</div>
      <div className="pk-tot">
        {totals.map(([k, v], i) => (
          <div key={k} className={i === totals.length - 1 ? 'pk-big' : undefined}>
            <span>{k} :</span>
            <span>{typeof v === 'number' ? money(v) : v}</span>
          </div>
        ))}
      </div>
    </div>
  );
}

/** Who prepared and printed it, the page line and the hospital footer. */
export function PrintFooter({ prepared, printedBy }: { prepared: string; printedBy: string }) {
  const p = usePrintProfile();
  const contact = [
    p.address,
    p.phone && `Phone ${p.phone}`,
    p.email && `Email ${p.email}`,
    p.gstin && `GSTIN ${p.gstin}`,
  ]
    .filter(Boolean)
    .join(' · ');
  return (
    <>
      <div className="pk-grow" />
      <div className="pk-people">
        <p>{prepared}</p>
        <p>
          <b>Printed By:</b> {printedBy} | <b>Printed On:</b> {new Date().toLocaleString('en-IN')} |{' '}
          <b>Signature:</b>
        </p>
      </div>
      {p.footerNote ? <p className="pk-note">{p.footerNote}</p> : null}
      <footer className="pk-ft">
        <img src={logo} alt="" />
        <div>
          <strong>{p.name}</strong>
          {contact ? <div>{contact}</div> : null}
        </div>
      </footer>
    </>
  );
}
