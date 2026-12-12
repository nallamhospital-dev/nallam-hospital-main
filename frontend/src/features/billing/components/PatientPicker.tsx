import { useQuery } from '@tanstack/react-query';
import { Search } from 'lucide-react';
import { useState } from 'react';
import { fetchPatients, type PatientRow } from '@/features/patient/api';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';

/** Find a registered patient by name, Patient ID or mobile (demo clinical-ui.js patientSearch). */
export function PatientPicker({ onPick }: { onPick: (p: PatientRow) => void }) {
  const [q, setQ] = useState('');
  const needle = useDebouncedValue(q.trim(), 250);
  const found = useQuery({
    queryKey: ['patients', 'pick', needle],
    queryFn: ({ signal }) => fetchPatients(needle, '', 0, signal),
    enabled: needle.length >= 2,
  });
  const rows = (found.data?.rows ?? []).slice(0, 6);
  return (
    <div>
      <div className="search">
        <Search aria-hidden="true" />
        <input
          className="input"
          type="search"
          aria-label="Find patient"
          placeholder="Search name, Patient ID or mobile…"
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
          }}
        />
      </div>
      {needle.length >= 2 && found.data ? (
        rows.length ? (
          <ul className="pick-list mt-1">
            {rows.map((p) => (
              <li key={p.id}>
                <button
                  type="button"
                  className="btn btn-ghost btn-block"
                  onClick={() => {
                    onPick(p);
                    setQ('');
                  }}
                >
                  <strong>{p.fullName}</strong>
                  <span className="muted small">
                    {' '}
                    · {p.uhid} · {p.mobile}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        ) : (
          <p className="muted small mt-1">
            No registered patient found. A new patient is registered at Reception first.
          </p>
        )
      ) : null}
    </div>
  );
}
