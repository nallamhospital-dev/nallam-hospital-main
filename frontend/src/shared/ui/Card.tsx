import type { ReactNode } from 'react';

interface CardProps {
  title?: string;
  sub?: string;
  actions?: ReactNode;
  className?: string;
  /** For a table that fills the card edge to edge (the demo's `card flush`). */
  flush?: boolean;
  children: ReactNode;
}

/** The demo's card(): header bar with title, optional sub-line and actions, then the body. */
export function Card({ title, sub, actions, className, flush = false, children }: CardProps) {
  const classes = ['card'];
  if (flush) classes.push('flush');
  if (className) classes.push(className);
  return (
    <section className={classes.join(' ')} aria-label={title}>
      {title ? (
        <header className="card-head">
          <div>
            <h2>{title}</h2>
            {sub ? <p className="muted small">{sub}</p> : null}
          </div>
          {actions ? <div className="card-actions">{actions}</div> : null}
        </header>
      ) : null}
      {flush ? children : <div className="card-body">{children}</div>}
    </section>
  );
}
