import { useQuery } from '@tanstack/react-query';
import {
  Download,
  Eye,
  FileText,
  FlaskConical,
  Lock,
  Megaphone,
  PenLine,
  Plus,
  Search,
  ShieldCheck,
  Users,
} from 'lucide-react';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { formatDateTime, formatRupees } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { CONTAINER, fetchLabTests, LAB_TESTS_KEY, type LabTest } from '../api';
import { Tube } from '../components/Tube';

type Status = 'active' | 'stopped' | 'all';
const inStatus = (t: LabTest, s: Status) => s === 'all' || t.active === (s === 'active');

const csvCell = (v: string | number) => {
  const s = String(v);
  // Excel runs a cell that starts with = + - or @ as a formula.
  return `"${(/^[=+\-@]/.test(s) ? `'${s}` : s).replaceAll('"', '""')}"`;
};

function exportCsv(tests: LabTest[]) {
  const head = [
    'Code',
    'Test',
    'Department',
    'Sample',
    'Tube',
    'Ready in (h)',
    'Price',
    'Prescription needed',
    'Consent needed',
    'Report shows',
    'Status',
    'Version',
  ];
  const lines = tests.map(({ test: t, active, version }) =>
    [
      t.code,
      t.name,
      t.department,
      t.sampleType,
      CONTAINER[t.container].name,
      t.tatHours,
      t.price,
      t.rxRequired ? 'Yes' : 'No',
      t.consentRequired ? 'Yes' : 'No',
      t.parameters
        .map((p) => {
          const normal =
            p.kind === 'TEXT' ? (p.expected ?? '') : `${String(p.low)} – ${String(p.high)}`;
          return `${p.name} [${normal}${p.unit ? ` ${p.unit}` : ''}]`;
        })
        .join('; '),
      active ? 'Offered' : 'Stopped',
      version,
    ]
      .map(csvCell)
      .join(','),
  );
  // The mark makes Excel read ₹, µ and – correctly.
  const url = URL.createObjectURL(
    new Blob(['\uFEFF', [head.join(','), ...lines].join('\n')], { type: 'text/csv' }),
  );
  const a = document.createElement('a');
  a.href = url;
  a.download = 'lab-test-list.csv';
  a.click();
  URL.revokeObjectURL(url);
}

function Rules({ test }: { test: LabTest['test'] }) {
  const ranges = test.parameters.some((p) => p.ranges.length > 0);
  if (
    !test.rxRequired &&
    !test.consentRequired &&
    !test.confidential &&
    !test.notifiable &&
    !ranges
  )
    return <span className="muted">—</span>;
  return (
    <span className="lx-chips">
      {test.rxRequired ? (
        <span className="lx-pill lx-warning" title="Not allowed on the patient's own request">
          <FileText aria-hidden="true" />
          Rx
        </span>
      ) : null}
      {test.consentRequired ? (
        <span className="lx-pill lx-purple" title="Signed consent needed">
          <PenLine aria-hidden="true" />
          Consent
        </span>
      ) : null}
      {test.confidential ? (
        <span className="lx-pill" title="Confidential: handed over in person only">
          <Lock aria-hidden="true" />
          Confidential
        </span>
      ) : null}
      {test.notifiable ? (
        <span className="lx-pill lx-warning" title="Notifiable disease">
          <Megaphone aria-hidden="true" />
          {test.notifiable}
        </span>
      ) : null}
      {ranges ? (
        <span className="lx-pill" title="Age / sex / pregnancy ranges">
          <Users aria-hidden="true" />
          Ranges
        </span>
      ) : null}
    </span>
  );
}

/** Lab Test list (demo lab/master.js renderTestList): what reception bills and the lab reports. */
export function LabTestsPage() {
  const navigate = useNavigate();
  const { data: me } = useCurrentUser();
  const edit = hasPermission(me, 'labtest.manage');
  const [q, setQ] = useState('');
  const [status, setStatus] = useState<Status>('active');
  const [dept, setDept] = useState<string | null>(null);
  const query = useQuery({ queryKey: LAB_TESTS_KEY, queryFn: fetchLabTests });
  const all = query.data ?? [];
  const needle = q.trim().toLowerCase();
  const rows = all.filter(
    (t) =>
      inStatus(t, status) &&
      (dept === null || t.test.department === dept) &&
      `${t.test.name} ${t.test.code}`.toLowerCase().includes(needle),
  );
  const depts = [...new Set(all.map((t) => t.test.department))].sort();
  return (
    <>
      <PageHeader subtitle="The hospital's lab tests, prices, tubes and normal ranges." />
      <div className="tm">
        <div className="tm-top">
          <label className="lw-scan tm-search">
            <Search aria-hidden="true" />
            <input
              type="search"
              aria-label="Find test"
              placeholder="Search test name or code"
              value={q}
              onChange={(e) => {
                setQ(e.target.value);
              }}
            />
          </label>
          <div className="lw-tools">
            <Button
              variant="ghost"
              disabled={!rows.length}
              onClick={() => {
                exportCsv(rows);
              }}
            >
              <Download aria-hidden="true" />
              Export
            </Button>
            {edit ? (
              <Link className="btn btn-primary" to="/lab/tests/new">
                <Plus aria-hidden="true" />
                Add test
              </Link>
            ) : null}
          </div>
        </div>
        <div className={edit ? 'tm-note' : 'tm-note ro'}>
          {edit ? <ShieldCheck aria-hidden="true" /> : <Eye aria-hidden="true" />}
          <span>
            {edit ? (
              <>
                You can change this list. Reception bills from it and the lab reports from it —{' '}
                <b>changes apply at every counter immediately</b>. Bills already made never change.
              </>
            ) : (
              'Only the Owner or an Admin can change this list.'
            )}
          </span>
        </div>
        {query.isError ? <Alert tone="danger">The test list could not be loaded.</Alert> : null}
        {query.isPending ? <Spinner dark /> : null}
        {query.data ? (
          <section className="lw-panel">
            <div className="lw-filters">
              {(
                [
                  ['active', 'Offered'],
                  ['stopped', 'Stopped'],
                  ['all', 'All'],
                ] as const
              ).map(([k, label]) => (
                <button
                  key={k}
                  type="button"
                  className={status === k ? 'lw-filter active' : 'lw-filter'}
                  aria-pressed={status === k}
                  onClick={() => {
                    setStatus(k);
                  }}
                >
                  {label}
                  <span>{all.filter((t) => inStatus(t, k)).length}</span>
                </button>
              ))}
              <span className="tm-sep" />
              {[null, ...depts].map((d) => (
                <button
                  key={d ?? ''}
                  type="button"
                  className={dept === d ? 'lw-filter active' : 'lw-filter'}
                  aria-pressed={dept === d}
                  onClick={() => {
                    setDept(d);
                  }}
                >
                  {d ?? 'All departments'}
                </button>
              ))}
            </div>
            {rows.length ? (
              <div className="table-scroll">
                <table className="table tm-table">
                  <thead>
                    <tr>
                      <th>Test</th>
                      <th>Department</th>
                      <th>Sample / tube</th>
                      <th>Report shows</th>
                      <th>Ready in</th>
                      <th>Rules</th>
                      <th className="ta-right">Price</th>
                      <th>Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((t) => (
                      <tr
                        key={t.id}
                        className={t.active ? 'clickable' : 'clickable tm-off'}
                        onClick={() => {
                          void navigate(`/lab/tests/${String(t.id)}`);
                        }}
                      >
                        <td>
                          <Link to={`/lab/tests/${String(t.id)}`}>
                            <strong>{t.test.name}</strong>
                          </Link>
                          <div className="cell-sub">
                            <span className="mono">{t.test.code}</span>
                            {t.version > 1
                              ? ` · v${String(t.version)}, changed ${formatDateTime(t.updatedAt)}`
                              : ''}
                          </div>
                        </td>
                        <td>{t.test.department}</td>
                        <td>
                          <span className="tm-tube">
                            <Tube container={t.test.container} />
                            <span>
                              {t.test.sampleType}
                              <small>{CONTAINER[t.test.container].name}</small>
                            </span>
                          </span>
                        </td>
                        <td className="small">
                          {t.test.parameters
                            .slice(0, 3)
                            .map((p) => p.name)
                            .join(', ')}
                          {t.test.parameters.length > 3 ? (
                            <span className="muted"> +{t.test.parameters.length - 3} more</span>
                          ) : null}
                        </td>
                        <td>{t.test.tatHours} h</td>
                        <td>
                          <Rules test={t.test} />
                        </td>
                        <td className="ta-right strong">{formatRupees(t.test.price)}</td>
                        <td>
                          <span className={`lx-status lx-st-${t.active ? 'success' : 'muted'}`}>
                            <i />
                            {t.active ? 'Offered' : 'Stopped'}
                          </span>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <EmptyState
                icon={FlaskConical}
                title={needle ? 'No test matches' : 'No tests here'}
                action={
                  edit ? (
                    <Link className="btn btn-primary" to="/lab/tests/new">
                      Add a test
                    </Link>
                  ) : undefined
                }
              >
                {needle ? `Nothing matches “${q.trim()}”.` : null}
              </EmptyState>
            )}
          </section>
        ) : null}
      </div>
    </>
  );
}
