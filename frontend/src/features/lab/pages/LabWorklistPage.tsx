import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  BadgeCheck,
  Check,
  CheckCircle2,
  Droplet,
  Keyboard,
  Lock,
  Megaphone,
  Monitor,
  ScanBarcode,
  ScanLine,
  Search,
  Send,
} from 'lucide-react';
import { useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { Button } from '@/shared/ui/Button';
import { Modal } from '@/shared/ui/Modal';
import { Spinner } from '@/shared/ui/Spinner';
import { CollectionDialog } from '../components/CollectionDialog';
import { fetchReportDesk, LAB_REPORTS_KEY } from '../reports';
import { receiveTube } from '../results';
import {
  callToken,
  collectTube,
  type DeskRow,
  fetchWorklist,
  LAB_DESK_KEY,
  TYPE_LONG,
  type VisitType,
  minutesSince,
  waited,
} from '../desk';

type Tab = 'collect' | 'receive' | 'results' | 'verify';

const TABS: {
  id: Tab;
  label: string;
  icon: typeof Droplet;
  late: number;
  empty: [string, string];
}[] = [
  {
    id: 'collect',
    label: 'To collect',
    icon: Droplet,
    late: 30,
    empty: [
      'Nobody waiting for a sample',
      'Paid lab tests appear here as soon as the counter bills them.',
    ],
  },
  {
    id: 'receive',
    label: 'To receive',
    icon: ScanLine,
    late: 20,
    empty: [
      'No tubes on the way',
      'Collected tubes wait here until they are scanned at the bench.',
    ],
  },
  {
    id: 'results',
    label: 'Enter results',
    icon: Keyboard,
    late: 90,
    empty: ['No results to enter', 'Samples appear here once they are received at the bench.'],
  },
  {
    id: 'verify',
    label: 'To verify',
    icon: BadgeCheck,
    late: 30,
    empty: ['Nothing to verify', 'Entered results wait here for the final check.'],
  },
];

const TAB_BY_ID = Object.fromEntries(TABS.map((t) => [t.id, t])) as Record<
  Tab,
  (typeof TABS)[number]
>;

const TUBE_CODE = /^(\d{8})-\d+$/;

function Priority({ p }: { p: DeskRow['priority'] }) {
  if (p === 'STAT') return <span className="h-stat">STAT</span>;
  if (p === 'URGENT') return <span className="h-urg">Urgent</span>;
  return <span className="h-muted">Routine</span>;
}

function matches(r: DeskRow, q: string) {
  if (!q) return true;
  return [r.sid, r.token, r.patient.name, r.patient.uhid ?? '', ...r.tests]
    .join(' ')
    .toLowerCase()
    .includes(q);
}

/**
 * The Lab Worklist (demo lab/workbench.js), collection step (docs/modules/07-lab-part2.md L2a):
 * one scan box, one table per step, one action per row; unpaid visits sit behind "waiting for
 * payment" and are never collected (LR-3).
 */
export function LabWorklistPage() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const user = useCurrentUser();
  const canWork = hasPermission(user.data, 'lab.work');
  const canDeliver = hasPermission(user.data, 'lab.deliver');
  const desk = useQuery({
    queryKey: [...LAB_REPORTS_KEY, 'desk'],
    queryFn: ({ signal }) => fetchReportDesk(signal),
    enabled: canDeliver,
    refetchInterval: 60_000,
  });
  const [tab, setTab] = useState<Tab>('collect');
  const [scan, setScan] = useState('');
  const [type, setType] = useState<VisitType | ''>('');
  const [statOnly, setStatOnly] = useState(false);
  const [collecting, setCollecting] = useState<number | null>(null);
  const [showHold, setShowHold] = useState(false);
  const list = useQuery({
    queryKey: [...LAB_DESK_KEY, 'worklist'],
    queryFn: ({ signal }) => fetchWorklist(signal),
    refetchInterval: 30_000,
  });
  const refresh = () => queryClient.invalidateQueries({ queryKey: LAB_DESK_KEY });
  const call = useMutation({
    mutationFn: (r: DeskRow) => callToken(r.id, r.version),
    onSuccess: (v) => {
      toast(`Token ${v.token} called — ${v.patient.name}. Shown on the token screen.`, 'success');
      void refresh();
    },
    onError: (e) => {
      toast(errorText(e, 'Could not call the token.'), 'error');
      void refresh();
    },
  });
  const collect = useMutation({
    mutationFn: ({ id, code }: { id: number; code: string }) => collectTube(id, code),
    onSuccess: (_v, { code }) => {
      toast(`${code} collected.`, 'success');
      void refresh();
    },
    onError: (e) => {
      toast(errorText(e, 'Could not collect the tube.'), 'error');
    },
  });

  const navigate = useNavigate();
  const receive = useMutation({
    mutationFn: async (codes: string[]) => {
      for (const c of codes) await receiveTube(c);
      return codes.length;
    },
    onSuccess: (n, codes) => {
      toast(
        n === 1 ? `${codes[0]} received in the lab.` : `${n} tubes received in the lab.`,
        'success',
      );
      void refresh();
    },
    onError: (e) => {
      toast(errorText(e, 'Could not receive the tube.'), 'error');
      void refresh();
    },
  });

  const q = scan.trim().toLowerCase();
  const all = useMemo(() => (list.data ? list.data[tab] : []), [list.data, tab]);
  const rows = all.filter(
    (r) => matches(r, q) && (!statOnly || r.priority === 'STAT') && (!type || r.type === type),
  );
  const current = TAB_BY_ID[tab];

  const onScan = () => {
    const code = scan.trim();
    if (!code || !list.data) return;
    const tube = TUBE_CODE.exec(code);
    const sid = tube ? tube[1] : code;
    const row = list.data.collect.find((r) => r.sid === sid);
    const only = rows.length === 1 ? rows[0] : undefined;
    setScan('');
    const onWay = tube ? list.data.receive.find((r) => r.onTheWayCodes.includes(code)) : undefined;
    if (onWay && canWork) {
      receive.mutate([code]);
    } else if (tube && row && canWork) {
      collect.mutate({ id: row.id, code });
    } else if (row && canWork) {
      setCollecting(row.id);
    } else if (only?.stage === 'COLLECT' && canWork) {
      setCollecting(only.id);
    } else if (!rows.length) {
      toast('No tube, SID or patient matches that.', 'error');
    }
  };

  if (!list.data) return <Spinner dark />;
  const hold = list.data.hold;
  return (
    <div className="h-lab">
      <section className="h-wl">
        <header className="h-head">
          <div>
            <h1>Lab Worklist</h1>
            <p>
              {new Date().toLocaleDateString('en-IN', {
                weekday: 'short',
                day: 'numeric',
                month: 'short',
              })}
            </p>
          </div>
          <label className="h-scan">
            <ScanBarcode size={15} aria-hidden />
            <input
              className="input"
              aria-label="Scan tube or SID"
              autoComplete="off"
              placeholder="Scan tube / SID, or type name, token"
              value={scan}
              onChange={(e) => {
                setScan(e.target.value);
              }}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  e.preventDefault();
                  onScan();
                }
              }}
            />
          </label>
          <div className="h-tools">
            {hold.length ? (
              <Button
                className="h-warnbtn"
                onClick={() => {
                  setShowHold(true);
                }}
              >
                <Lock size={14} aria-hidden />
                {hold.length} waiting for payment
              </Button>
            ) : null}
            <Link className="btn btn-secondary" to="/lab/display" target="_blank">
              <Monitor size={15} aria-hidden />
              Token screen
            </Link>
          </div>
        </header>
        <div className="h-box">
          <nav className="h-tabs" aria-label="Lab steps">
            {TABS.map((t) => {
              const n = list.data[t.id].length;
              const stat = list.data[t.id].some((r) => r.priority === 'STAT');
              const Icon = t.icon;
              return (
                <button
                  type="button"
                  key={t.id}
                  className={`h-tab ${t.id === tab ? 'on' : ''}`}
                  onClick={() => {
                    setTab(t.id);
                  }}
                >
                  <Icon size={14} aria-hidden />
                  {t.label}
                  <span className={`h-c ${stat && t.id !== tab ? 'stat' : ''}`}>{n}</span>
                </button>
              );
            })}
            {canDeliver ? (
              <Link className="h-tab" to="/lab/reports">
                <Send size={14} aria-hidden />
                Ready to send
                <span className="h-c">
                  {(desk.data ?? []).filter((l) => l.status === 'READY' && !l.confidential).length}
                </span>
              </Link>
            ) : null}
          </nav>
          <div className="h-filters">
            <label>
              Patient type{' '}
              <select
                className="input input-sm"
                value={type}
                onChange={(e) => {
                  setType(e.target.value as VisitType | '');
                }}
              >
                <option value="">All ({all.length})</option>
                {(Object.keys(TYPE_LONG) as VisitType[]).map((k) => {
                  const n = all.filter((r) => r.type === k).length;
                  return (
                    <option key={k} value={k} disabled={!n}>
                      {TYPE_LONG[k]} ({n})
                    </option>
                  );
                })}
              </select>
            </label>
            <label className="h-check">
              <input
                type="checkbox"
                checked={statOnly}
                onChange={(e) => {
                  setStatOnly(e.target.checked);
                }}
              />{' '}
              STAT only
            </label>
            {tab === 'receive' && canWork && rows.length > 1 ? (
              <Button
                size="sm"
                disabled={receive.isPending}
                onClick={() => {
                  receive.mutate(rows.flatMap((r) => r.onTheWayCodes));
                }}
              >
                <Check size={14} aria-hidden />
                Receive all {rows.length}
              </Button>
            ) : null}
          </div>
          <div className="h-tablewrap">
            <table className="h-table h-wltable">
              <thead>
                <tr>
                  <th className="h-sno">S.No</th>
                  <th>Type</th>
                  <th>Token / Bed</th>
                  <th>SID</th>
                  <th>Patient</th>
                  <th>Tests</th>
                  <th>Priority</th>
                  <th>Waiting</th>
                  <th aria-label="Action" />
                </tr>
              </thead>
              <tbody>
                {rows.length ? (
                  rows.map((r, i) => (
                    <WorklistRow
                      key={r.id}
                      no={i + 1}
                      row={r}
                      tab={tab}
                      late={current.late}
                      canWork={canWork}
                      busy={call.isPending}
                      onCall={() => {
                        call.mutate(r);
                      }}
                      onCollect={() => {
                        setCollecting(r.id);
                      }}
                      onReceive={() => {
                        receive.mutate(r.onTheWayCodes);
                      }}
                      onOpen={() => {
                        void navigate(`/lab/visits/${r.id}`);
                      }}
                    />
                  ))
                ) : (
                  <tr>
                    <td colSpan={9} className="h-empty">
                      {q ? (
                        <Search size={18} aria-hidden />
                      ) : (
                        <CheckCircle2 size={18} aria-hidden />
                      )}
                      <b>{q ? 'No match' : current.empty[0]}</b>
                      <span>{q ? `Nobody here matches “${scan.trim()}”.` : current.empty[1]}</span>
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </div>
      </section>
      {collecting !== null ? (
        <CollectionDialog
          visitId={collecting}
          onClose={() => {
            setCollecting(null);
            void refresh();
          }}
        />
      ) : null}
      {showHold ? (
        <Modal
          title="Waiting for payment"
          subtitle="Do not collect these samples. Send the patient to the main counter."
          onClose={() => {
            setShowHold(false);
          }}
          footer={
            <Button
              onClick={() => {
                setShowHold(false);
              }}
            >
              Close
            </Button>
          }
        >
          <table className="h-table">
            <thead>
              <tr>
                <th>Patient</th>
                <th>SID</th>
                <th>Bill</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              {hold.map((r) => (
                <tr key={r.id}>
                  <td>{r.patient.name}</td>
                  <td className="mono">{r.sid}</td>
                  <td className="mono">{r.billNo ?? '—'}</td>
                  <td>{r.gate}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Modal>
      ) : null}
    </div>
  );
}

function WorklistRow({
  no,
  row: r,
  tab,
  late,
  canWork,
  busy,
  onCall,
  onCollect,
  onReceive,
  onOpen,
}: {
  no: number;
  row: DeskRow;
  tab: Tab;
  late: number;
  canWork: boolean;
  busy: boolean;
  onCall: () => void;
  onCollect: () => void;
  onReceive: () => void;
  onOpen: () => void;
}) {
  const mins = minutesSince(r.waitingSince);
  const line =
    tab === 'receive'
      ? `${r.onTheWay} tube${r.onTheWay > 1 ? 's' : ''} on the way`
      : tab === 'results'
        ? `${r.toEnter} test${r.toEnter > 1 ? 's' : ''} to enter`
        : tab === 'verify'
          ? `${r.toVerify} test${r.toVerify > 1 ? 's' : ''} to verify`
          : r.collected
            ? `${r.collected} of ${r.tubes} tubes collected`
            : r.tokenStatus === 'CALLED' && r.calledAt
              ? `Called ${new Date(r.calledAt).toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' })}`
              : '';
  return (
    <tr
      data-id={r.id}
      onClick={(e) => {
        if (!(e.target as HTMLElement).closest('button')) onOpen();
      }}
    >
      <td className="h-sno">{no}</td>
      <td className="h-type" title={TYPE_LONG[r.type]}>
        {r.type}
      </td>
      <td>{r.point === 'CASUALTY' ? 'Casualty' : r.token}</td>
      <td className="mono">{r.sid}</td>
      <td className="h-pt">
        <b>{r.patient.name}</b>
        <small>{[r.patient.ageText, r.patient.gender].filter(Boolean).join(' / ')}</small>
      </td>
      <td className="h-tests">
        {r.tests.join(', ')}
        {line ? <div className="h-line">{line}</div> : null}
        {tab === 'verify' && r.critical ? (
          <div className="h-line">
            <span className="danger">Critical value</span>
          </div>
        ) : null}
        {r.overTat ? (
          <div className="h-line">
            <span className="danger">Over TAT</span>
          </div>
        ) : null}
      </td>
      <td>
        <Priority p={r.priority} />
      </td>
      <td className={mins > late ? 'h-late' : ''}>{waited(r.waitingSince)}</td>
      <td className="ta-right">
        {tab === 'collect' && canWork ? (
          <span className="h-rowbtns">
            {r.point === 'OPD' ? (
              <Button size="sm" disabled={busy} onClick={onCall}>
                <Megaphone size={14} aria-hidden />
                {r.tokenStatus === 'CALLED' ? 'Call again' : 'Call'}
              </Button>
            ) : null}
            <Button size="sm" variant="primary" onClick={onCollect}>
              Collect
            </Button>
          </span>
        ) : tab === 'receive' && canWork ? (
          <Button size="sm" variant="primary" disabled={busy} onClick={onReceive}>
            Receive
          </Button>
        ) : tab === 'results' && canWork ? (
          <Button size="sm" variant="primary" onClick={onOpen}>
            Enter results
          </Button>
        ) : tab === 'verify' ? (
          <Button size="sm" onClick={onOpen}>
            Open
          </Button>
        ) : null}
      </td>
    </tr>
  );
}
