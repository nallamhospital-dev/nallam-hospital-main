import type { KeyboardEvent } from 'react';
import { nextSort, type SortState } from '@/shared/lib/sort';

interface Props {
  label: string;
  sortKey: string;
  sort: SortState;
  onSort: (next: SortState) => void;
  className?: string;
}

/** A sortable column header with the demo's classes and ↕ / ▲ / ▼ mark. */
export function SortableTh({ label, sortKey, sort, onSort, className }: Props) {
  const active = sort.key === sortKey;
  const toggle = () => {
    onSort(nextSort(sort, sortKey));
  };
  const onKey = (e: KeyboardEvent<HTMLTableCellElement>) => {
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      toggle();
    }
  };
  return (
    <th
      className={['sortable', active ? 'sorted' : '', className ?? ''].filter(Boolean).join(' ')}
      aria-sort={active ? (sort.dir === 'asc' ? 'ascending' : 'descending') : 'none'}
      tabIndex={0}
      onClick={toggle}
      onKeyDown={onKey}
    >
      {label}
      <span className="sort-ic" aria-hidden="true">
        {active ? (sort.dir === 'asc' ? '▲' : '▼') : '↕'}
      </span>
    </th>
  );
}
