import { useQuery } from '@tanstack/react-query';
import { Download, FileCheck2, Search } from 'lucide-react';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { formatDateTime } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { downloadCsv } from '../csv';
import { type DeskLine, fetchReportDesk, LAB_REPORTS_KEY } from '../reports';

type Tab = 'ready' | 'partial' | 'sent' | 'handed' | 'uncollected';

const TABS: { id: Tab; label: string; has: (l: DeskLine) => boolean }[] = [
  { id: 'ready', label: 'Ready', has: (l) => l.status === 'READY' },
  { id: 'partial', label: 'Partial', has: (l) => l.status === 'PARTIAL' },
  { id: 'sent', label: 'Sent', has: (l) => l.status === 'SENT' },
  { id: 'handed', label: 'Handed over', has: (l) => l.status === 'HANDED_OVER' },
  { id: 'uncollected', label: 'Not collected', has: (l) => l.uncollected },
];

const statusText = (l: DeskLine) =>
  l.status === 'PARTIAL'
    ? 'Some tests pending'
    : l.status === 'HANDED_OVER'
      ? `Collected by ${l.handedToName ?? 'patient'}`
      : l.status === 'SENT'
        ? 'Told by WhatsApp, not collected yet'
        : l.amendedSinceHandover
          ? 'Amended — give the new copy'
          : 'Ready';

/** Report Desk (demo labdesk.js renderReportDesk): find, print and hand over reports. */
export function ReportDeskPage() {
  const navigate = useNavigate();
  const [tab, setTab] = useState<Tab>('ready');
  const [q, setQ] = useState('');
  const desk = useQuery({
    queryKey: [...LAB_REPORTS_KEY, 'desk'],
    queryFn: ({ signal }) => fetchReportDesk(signal),
    refetchInterval: 60_000,
  });
  if (desk.isError) return <Alert tone="danger">The reports could not be loaded. Try again.</Alert>;
  if (!desk.data) return <Spinner dark />;
  const needle = q.trim().toLowerCase();
  const found = desk.data.filter((l) =>
    [l.sid, l.patientName, l.mobile ?? '', l.uhid ?? ''].join(' ').toLowerCase().includes(needle),
  );
  const has = TABS.find((t) => t.id === tab)?.has ?? (() => true);
  const rows = found.filter(has);
  return (
    <>
      <PageHeader
        subtitle="Search, print, send and hand over lab reports. Handed-over reports stay here for 30 days."
        actions={
          <Button
            disabled={!rows.length}
            onClick={() => {
              downloadCsv(`lab-reports-${tab}.csv`, [
                ['SID', 'Patient', 'Patient ID', 'Mobile', 'Tests', 'Doctor', 'Ready', 'Status'],
                ...rows.map((l) => [
                  l.sid,
                  l.patientName,
                  l.uhid,
                  l.mobile,
                  l.tests,
                  l.doctor,
                  l.readyAt ? formatDateTime(l.readyAt) : '',
                  statusText(l),
                ]),
              ]);
            }}
          >
            <Download size={15} aria-hidden />
            Export CSV
          </Button>
        }
      />
      <div className="h-box">
        <nav className="h-tabs" aria-label="Report status">
          {TABS.map((t) => (
            <button
              type="button"
              key={t.id}
              className={`h-tab ${t.id === tab ? 'on' : ''}`}
              onClick={() => {
                setTab(t.id);
              }}
            >
              {t.label}
              <span className="h-c">{found.filter(t.has).length}</span>
            </button>
          ))}
        </nav>
        <div className="h-filters">
          <label>
            <Search size={14} aria-hidden />
            <input
              className="input input-sm"
              aria-label="Search reports"
              placeholder="SID, patient, mobile, Patient ID"
              value={q}
              onChange={(e) => {
                setQ(e.target.value);
              }}
            />
          </label>
        </div>
        <div className="h-tablewrap">
          <table className="h-table h-wltable">
            <thead>
              <tr>
                <th>SID</th>
                <th>Patient</th>
                <th>Tests</th>
                <th>Doctor</th>
                <th>Ready</th>
                <th>Status</th>
                <th aria-label="Action" />
              </tr>
            </thead>
            <tbody>
              {rows.map((l) => (
                <tr
                  key={l.id}
                  data-id={l.id}
                  onClick={(e) => {
                    if (!(e.target as HTMLElement).closest('a'))
                      void navigate(`/lab/visits/${l.id}`);
                  }}
                >
                  <td className="mono">{l.sid}</td>
                  <td className="h-pt">
                    <b>{l.patientName}</b>
                    <small>{l.mobile}</small>
                  </td>
                  <td>{l.tests}</td>
                  <td>{l.doctor ?? '—'}</td>
                  <td>{l.readyAt ? formatDateTime(l.readyAt) : '—'}</td>
                  <td>
                    {statusText(l)}
                    {l.uncollected ? (
                      <div className="h-line">
                        <span className="h-warn">Not collected</span>
                      </div>
                    ) : null}
                    {l.due > 0 && l.status !== 'HANDED_OVER' ? (
                      <div className="h-line">₹{l.due.toFixed(2)} due</div>
                    ) : null}
                    {l.confidential ? (
                      <div className="h-line">Confidential — by the lab only</div>
                    ) : null}
                  </td>
                  <td className="ta-right">
                    <Link className="btn btn-sm btn-secondary" to={`/lab/visits/${l.id}`}>
                      Open
                    </Link>
                  </td>
                </tr>
              ))}
              {rows.length ? null : (
                <tr>
                  <td colSpan={7} className="h-empty">
                    <FileCheck2 size={18} aria-hidden />
                    <b>{needle ? 'No match' : 'Nothing here'}</b>
                    <span>Verified reports appear here.</span>
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </>
  );
}
