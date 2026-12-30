import { useQuery } from '@tanstack/react-query';
import { Search } from 'lucide-react';
import { useState } from 'react';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { searchReceivable, STORE_KEY, type Option } from '../api';

/** Search box over the Item List; picking a result clears the box for the next one. */
export function ItemFinder({
  label,
  placeholder,
  onPick,
}: {
  label: string;
  placeholder: string;
  onPick: (item: Option) => void;
}) {
  const [q, setQ] = useState('');
  const needle = useDebouncedValue(q.trim(), 200);
  const items = useQuery({
    queryKey: [...STORE_KEY, 'receivable', needle],
    queryFn: ({ signal }) => searchReceivable(needle, signal),
    enabled: needle.length >= 2,
  });
  return (
    <div className="item-find">
      <div className="search">
        <Search aria-hidden="true" />
        <input
          className="input"
          type="search"
          aria-label={label}
          placeholder={placeholder}
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
          }}
        />
      </div>
      {needle.length >= 2 && items.data ? (
        <ul className="pick-list mt-1">
          {items.data.slice(0, 8).map((o) => (
            <li key={o.id}>
              <button
                type="button"
                className="btn btn-ghost btn-block"
                onClick={() => {
                  onPick(o);
                  setQ('');
                }}
              >
                <strong>{o.name}</strong>
                <span className="muted small">
                  {' '}
                  · {o.type} · {o.unit}
                </span>
              </button>
            </li>
          ))}
          {items.data.length ? null : <li className="muted small bi-none">No item found</li>}
        </ul>
      ) : null}
    </div>
  );
}
