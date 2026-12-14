import { useQuery } from '@tanstack/react-query';
import { CheckCheck, Clock, Monitor, Plus, Users, Wallet } from 'lucide-react';
import { Link, useNavigate } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { formatDateTime } from '@/shared/lib/format';
import { Badge } from '@/shared/ui/Badge';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchDesk, OP_KEY, STATUS_LABEL, STATUS_TONE, TYPE_LABEL } from '../api';

const initials = (name: string) =>
  name
    .replace(/^Dr\.?\s*/i, '')
    .split(/\s+/)
    .map((w) => w[0] ?? '')
    .join('')
    .slice(0, 2)
    .toUpperCase();

/** OP Desk (demo op.js desk): every doctor's queue today, then today's visits. */
export function OpDeskPage() {
  const navigate = useNavigate();
  const { data: me } = useCurrentUser();
  const desk = useQuery({
    queryKey: [...OP_KEY, 'desk'],
    queryFn: ({ signal }) => fetchDesk(signal),
    refetchInterval: 30_000,
  });
  const d = desk.data;
  const total = (k: 'waiting' | 'seen' | 'feePending') =>
    d ? d.doctors.reduce((t, x) => t + x[k], 0) : 0;
  return (
    <>
      <PageHeader
        subtitle="Today's outpatients: who is waiting for which doctor, who is with the doctor, who is done."
        actions={
          <>
            <Link className="btn btn-secondary" to="/op/display" target="_blank">
              <Monitor aria-hidden="true" />
              Token screen
            </Link>
            {hasPermission(me, 'op.register') ? (
              <Link className="btn btn-primary" to="/op/new">
                <Plus aria-hidden="true" />
                New OP visit
              </Link>
            ) : null}
          </>
        }
      />
      {!d ? (
        <Spinner dark />
      ) : (
        <>
          <div className="kpis mb-2">
            <div className="kpi kpi-teal">
              <div className="kpi-icon">
                <Users aria-hidden="true" />
              </div>
              <div>
                <div className="kpi-label">Visits today</div>
                <div className="kpi-value">{d.visits.length}</div>
              </div>
            </div>
            <div className="kpi kpi-warning">
              <div className="kpi-icon">
                <Clock aria-hidden="true" />
              </div>
              <div>
                <div className="kpi-label">Waiting</div>
                <div className="kpi-value">{total('waiting')}</div>
              </div>
            </div>
            <div className="kpi kpi-success">
              <div className="kpi-icon">
                <CheckCheck aria-hidden="true" />
              </div>
              <div>
                <div className="kpi-label">Seen</div>
                <div className="kpi-value">{total('seen')}</div>
              </div>
            </div>
            <div className="kpi kpi-danger">
              <div className="kpi-icon">
                <Wallet aria-hidden="true" />
              </div>
              <div>
                <div className="kpi-label">Fee pending</div>
                <div className="kpi-value">{total('feePending')}</div>
              </div>
            </div>
          </div>
          {d.doctors.length ? (
            <div className="doc-board mb-2">
              {d.doctors.map((doc) => (
                <div className="doc-card" key={doc.doctorId}>
                  <div className="doc-card-head">
                    <span className="doc-av">{initials(doc.doctorName)}</span>
                    <div>
                      <strong>{doc.doctorName}</strong>
                      <small>
                        {doc.departmentName}
                        {doc.room ? ` · Room ${doc.room}` : ''}
                      </small>
                    </div>
                  </div>
                  <div className="doc-card-body">
                    <div>
                      <div className="muted small">Now serving</div>
                      <div className="token-big">{doc.nowServing ?? '—'}</div>
                    </div>
                  </div>
                  <div className="doc-card-foot">
                    <span>{doc.waiting} waiting</span>
                    <span>{doc.seen} seen</span>
                    {doc.feePending ? <span>{doc.feePending} fee pending</span> : null}
                  </div>
                </div>
              ))}
            </div>
          ) : null}
          <section className="card">
            <header className="card-head">
              <h2>Today&apos;s visits</h2>
            </header>
            {d.visits.length ? (
              <div className="table-scroll">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Token</th>
                      <th>Patient</th>
                      <th>Doctor</th>
                      <th>Type</th>
                      <th>Status</th>
                      <th>Registered</th>
                    </tr>
                  </thead>
                  <tbody>
                    {d.visits.map((v) => (
                      <tr
                        key={v.id}
                        className={v.emergency ? 'clickable row-er' : 'clickable'}
                        onClick={() => {
                          void navigate(`/op/visits/${String(v.id)}`);
                        }}
                      >
                        <td className="mono strong">{v.token}</td>
                        <td>
                          <div className="cell-main">{v.patientName}</div>
                          <div className="cell-sub">
                            {v.uhid} · {v.age}y {v.gender}
                          </div>
                        </td>
                        <td>
                          <div className="cell-main">{v.doctorName}</div>
                          <div className="cell-sub">{v.departmentName}</div>
                        </td>
                        <td>{TYPE_LABEL[v.visitType]}</td>
                        <td>
                          <Badge tone={STATUS_TONE[v.status]}>{STATUS_LABEL[v.status]}</Badge>
                        </td>
                        <td className="small">{formatDateTime(v.createdAt)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <EmptyState icon={Users} title="No visits yet today" />
            )}
          </section>
        </>
      )}
    </>
  );
}
