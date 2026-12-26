import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { ChevronLeft, ChevronRight, Eye, Search, UserPlus, UserSearch } from 'lucide-react';
import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useDebouncedValue } from '@/shared/hooks/useDebouncedValue';
import { avatarTone } from '@/shared/lib/avatarTone';
import { formatDate } from '@/shared/lib/format';
import { initials } from '@/shared/lib/initials';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { sortParam, type SortState } from '@/shared/lib/sort';
import { SortableTh } from '@/shared/ui/SortableTh';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { fetchPatients, fetchSummary, showMobile } from '../api';
import { fetchVisitedThisMonth } from '@/features/op/api';

/** The server's own order when no sort is sent: newest registration first, as in the demo. */
const DEFAULT_SORT: SortState = { key: 'registered', dir: 'desc' };

const COLUMNS: readonly [string, string][] = [
  ['uhid', 'Patient ID'],
  ['name', 'Name'],
  ['age', 'Age / Gender'],
  ['mobile', 'Mobile'],
  ['area', 'Area'],
  ['registered', 'Registered'],
];

/** Patients (demo patients.js renderList): search on the server, 20 a page (K04 §4). */
export function PatientsPage() {
  const me = useCurrentUser().data;
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const [gender, setGender] = useState('');
  const [page, setPage] = useState(0);
  const [sort, setSort] = useState<SortState>(DEFAULT_SORT);
  const sortBy = sortParam(sort, DEFAULT_SORT);
  const search = useDebouncedValue(q, 200);
  const summary = useQuery({
    queryKey: ['patients', 'summary'],
    queryFn: ({ signal }) => fetchSummary(signal),
  });
  const rows = useQuery({
    queryKey: ['patients', 'list', search, gender, page, sortBy],
    queryFn: ({ signal }) => fetchPatients(search, gender, page, signal, sortBy),
    placeholderData: keepPreviousData,
  });
  const seesVisits = hasPermission(me, 'op.view');
  const visited = useQuery({
    queryKey: ['patients', 'visited'],
    queryFn: fetchVisitedThisMonth,
    enabled: seesVisits,
  });
  const data = rows.data;
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  const s = summary.data;
  const register = hasPermission(me, 'patient.register') ? (
    <Link className="btn btn-primary" to="/patients/new">
      <UserPlus aria-hidden="true" />
      Register patient
    </Link>
  ) : null;

  return (
    <>
      <PageHeader
        subtitle="Every patient gets one Patient ID. All their bills and visits are kept under that ID."
        actions={register}
      />
      <section className="inv-zones" aria-label="Patient registry summary">
        <ZoneCard
          icon="patients"
          tone="navy"
          label="Registered Patients"
          value={s ? s.total : '—'}
          sub="One Patient ID each"
        />
        <ZoneCard
          icon="users"
          tone="teal"
          label="Registered Today"
          value={s ? s.registeredToday : '—'}
          sub="New Patient IDs"
        />
        <ZoneCard
          icon="opQueue"
          tone="info"
          label="Visited This Month"
          value={visited.data ? visited.data.patients : '—'}
          sub={seesVisits ? 'Different patients seen in OP' : 'Shown to OP staff'}
        />
        <ZoneCard
          icon="alerts"
          tone={s && s.withAllergies ? 'warn' : 'ok'}
          label="With Allergies Noted"
          value={s ? s.withAllergies : '—'}
          sub="Safety flags recorded"
        />
      </section>
      <section className="inv-workbench card">
        <div className="toolbar inv-toolbar">
          <div className="search search-wide">
            <Search aria-hidden="true" />
            <input
              className="input"
              type="search"
              aria-label="Search patients"
              placeholder="Search by name, Patient ID or mobile number…"
              value={q}
              autoFocus
              onChange={(e) => {
                setQ(e.target.value);
                setPage(0);
              }}
            />
          </div>
          <select
            className="input"
            aria-label="Gender"
            value={gender}
            onChange={(e) => {
              setGender(e.target.value);
              setPage(0);
            }}
          >
            <option value="">All genders</option>
            <option value="M">Male</option>
            <option value="F">Female</option>
            <option value="O">Other</option>
          </select>
        </div>
        {rows.isError ? (
          <Alert tone="danger">
            {rows.error instanceof ApiRequestError
              ? rows.error.message
              : 'The server could not be reached. Check the network and try again.'}
          </Alert>
        ) : null}
        {data && data.rows.length ? (
          <>
            <div className="table-scroll">
              <table className="table">
                <thead>
                  <tr>
                    {COLUMNS.map(([key, label]) => (
                      <SortableTh
                        key={key}
                        label={label}
                        sortKey={key}
                        sort={sort}
                        onSort={(next) => {
                          setSort(next);
                          setPage(0);
                        }}
                      />
                    ))}
                    <th aria-label="Actions" />
                  </tr>
                </thead>
                <tbody>
                  {data.rows.map((p) => (
                    <tr
                      key={p.id}
                      className="clickable"
                      onClick={() => {
                        void navigate(`/patients/${String(p.id)}`);
                      }}
                    >
                      <td>
                        <Link className="mono strong" to={`/patients/${String(p.id)}`}>
                          {p.uhid}
                        </Link>
                      </td>
                      <td>
                        <div className="who">
                          <span className={`avatar avatar-sm ${avatarTone(p.fullName)}`}>
                            {initials(p.fullName)}
                          </span>
                          <div>
                            <div className="cell-main">{p.fullName}</div>
                            {p.allergies ? (
                              <span className="tag tag-danger">Allergy: {p.allergies}</span>
                            ) : null}
                          </div>
                        </div>
                      </td>
                      <td>
                        {p.ageText} · {p.gender}
                      </td>
                      <td>
                        <span className="mono small">{showMobile(p.mobile)}</span>
                      </td>
                      <td>
                        <span className="cell-sub">
                          {[p.address, p.city].filter(Boolean).join(', ')}
                        </span>
                      </td>
                      <td>{formatDate(p.registeredAt)}</td>
                      <td className="t-right">
                        <div className="row-actions">
                          <Link
                            className="btn btn-ghost btn-sm"
                            to={`/patients/${String(p.id)}`}
                            aria-label={`Open ${p.uhid}`}
                          >
                            <Eye aria-hidden="true" />
                          </Link>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="toolbar">
              <span className="muted small">
                {data.total} patients · page {data.page + 1} of {pages}
              </span>
              <span className="spacer" />
              <Button
                size="sm"
                disabled={page === 0}
                aria-label="Previous page"
                onClick={() => {
                  setPage(page - 1);
                }}
              >
                <ChevronLeft aria-hidden="true" />
              </Button>
              <Button
                size="sm"
                disabled={page + 1 >= pages}
                aria-label="Next page"
                onClick={() => {
                  setPage(page + 1);
                }}
              >
                <ChevronRight aria-hidden="true" />
              </Button>
            </div>
          </>
        ) : data ? (
          <EmptyState icon={UserSearch} title="No patient found" action={register}>
            Check the spelling or mobile number, or register a new patient.
          </EmptyState>
        ) : null}
      </section>
    </>
  );
}
