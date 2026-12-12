import { useQuery } from '@tanstack/react-query';
import { Compass, Search, SearchX, UsersRound } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import { fetchPatients, showMobile } from '@/features/patient/api';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { visibleNavigation } from './navigation';

interface Hit {
  key: string;
  to: string;
  title: string;
  sub: string;
}

/**
 * The demo's top-bar search: patients (when the user may view them) and pages. Billing and stock
 * modules add their own records here when they are built.
 */
export function GlobalSearch({ permissions }: { permissions: readonly string[] }) {
  const [query, setQuery] = useState('');
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);
  const wrapRef = useRef<HTMLDivElement>(null);
  const navigate = useNavigate();

  const text = query.trim().toLowerCase();
  const settled = useDebouncedValue(text, 200);
  const canSeePatients = permissions.includes('patient.view');
  const patients = useQuery({
    queryKey: ['patients', 'global-search', settled],
    enabled: canSeePatients && settled.length >= 2,
    queryFn: ({ signal }) => fetchPatients(settled, '', 0, signal),
  });
  const patientHits: Hit[] =
    text.length < 2 || !canSeePatients
      ? []
      : (patients.data?.rows ?? []).slice(0, 5).map((p) => ({
          key: `p${String(p.id)}`,
          to: `/patients/${String(p.id)}`,
          title: p.fullName,
          sub: `${p.uhid} · ${showMobile(p.mobile)}`,
        }));
  const pageHits: Hit[] =
    text.length < 2
      ? []
      : visibleNavigation(permissions)
          .flatMap((section) => section.items)
          .filter((item) => item.label.toLowerCase().includes(text))
          .map((item) => ({ key: item.id, to: item.to, title: item.label, sub: item.to }));
  const hits = [...patientHits, ...pageHits];

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const target = e.target instanceof HTMLElement ? e.target : null;
      if (
        e.key === '/' &&
        !target?.closest('input, textarea, select, [contenteditable]') &&
        !document.querySelector('.modal-backdrop')
      ) {
        e.preventDefault();
        inputRef.current?.focus();
      }
    };
    const onClick = (e: MouseEvent) => {
      if (e.target instanceof Node && !wrapRef.current?.contains(e.target)) setOpen(false);
    };
    document.addEventListener('keydown', onKey);
    document.addEventListener('mousedown', onClick);
    return () => {
      document.removeEventListener('keydown', onKey);
      document.removeEventListener('mousedown', onClick);
    };
  }, []);

  const go = (item: Hit | undefined) => {
    if (!item) return;
    setOpen(false);
    setQuery('');
    inputRef.current?.blur();
    void navigate(item.to);
  };

  const section = (title: string, Icon: typeof Compass, items: Hit[], offset: number) =>
    items.length ? (
      <div className="gs-sec">
        <div className="gs-h">
          <Icon aria-hidden="true" />
          {title}
        </div>
        {items.map((item, i) => (
          <a
            key={item.key}
            href={item.to}
            className={offset + i === active ? 'gs-item active' : 'gs-item'}
            onClick={(e) => {
              e.preventDefault();
              go(item);
            }}
          >
            <strong>{item.title}</strong>
            <span>{item.sub}</span>
          </a>
        ))}
      </div>
    ) : null;

  return (
    <div className="tb-search" ref={wrapRef}>
      <Search aria-hidden="true" />
      <input
        ref={inputRef}
        className="input"
        type="search"
        placeholder="Search patient, page…"
        aria-label="Global search"
        value={query}
        onChange={(e) => {
          setQuery(e.target.value);
          setActive(0);
          setOpen(true);
        }}
        onFocus={() => {
          setOpen(true);
        }}
        onKeyDown={(e) => {
          if (e.key === 'ArrowDown') {
            e.preventDefault();
            setActive((i) => Math.min(hits.length - 1, i + 1));
          } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            setActive((i) => Math.max(0, i - 1));
          } else if (e.key === 'Enter') {
            e.preventDefault();
            go(hits[active] ?? hits[0]);
          } else if (e.key === 'Escape') {
            setOpen(false);
            inputRef.current?.blur();
          }
        }}
      />
      <kbd className="tb-kbd" aria-hidden="true">
        /
      </kbd>
      {open && text.length >= 2 ? (
        <div className="gs-results">
          {hits.length ? (
            <>
              {section('Patients', UsersRound, patientHits, 0)}
              {section('Pages', Compass, pageHits, patientHits.length)}
            </>
          ) : (
            <div className="gs-empty">
              <SearchX aria-hidden="true" />
              No results for “{query.trim()}”
            </div>
          )}
        </div>
      ) : null}
    </div>
  );
}
