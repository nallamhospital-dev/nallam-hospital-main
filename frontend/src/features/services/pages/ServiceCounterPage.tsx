import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, CheckCircle2, ClipboardPlus, Search, Undo2 } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { errorText } from '@/shared/lib/errorText';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import {
  completeService,
  fetchWorklist,
  SERVICES_KEY,
  withdrawRequest,
  type ServiceItem,
} from '../api';
import { RequestServicesDialog } from '../components/RequestServicesDialog';
import { ServiceRow } from '../components/ServiceRow';

type Tab = 'ready' | 'hold' | 'req' | 'done';

const IN_TAB: Record<Tab, (i: ServiceItem) => boolean> = {
  ready: (i) => i.ready,
  hold: (i) => !i.ready && (i.status === 'BILLED' || i.status === 'PAID'),
  req: (i) => i.status === 'REQUESTED',
  done: (i) => i.status === 'COMPLETED',
};

/**
 * Service Counter (demo service-counter.js, K08 §1): ECG, injection, nebulization and other
 * services are done only once the bill clears; the server checks it again on "Mark done".
 */
export function ServiceCounterPage() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const { data: me } = useCurrentUser();
  const canWork = hasPermission(me, 'service.work');
  const canRequest = hasPermission(me, 'service.request');
  const canBill = ['hbill.create', 'billing.walkin'].some((c) => hasPermission(me, c));
  const [tab, setTab] = useState<Tab>('ready');
  const [q, setQ] = useState('');
  const [requesting, setRequesting] = useState(false);
  const [doing, setDoing] = useState<ServiceItem | null>(null);
  const [notes, setNotes] = useState('');
  const [withdrawing, setWithdrawing] = useState<ServiceItem | null>(null);
  const list = useQuery({ queryKey: [...SERVICES_KEY, 'worklist'], queryFn: fetchWorklist });

  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: SERVICES_KEY });
  };
  const done = useMutation({
    mutationFn: (i: ServiceItem) => completeService(i.id, notes),
    onSuccess: (i) => {
      toast(`${i.name} completed.`, 'success');
      setDoing(null);
      setNotes('');
      refresh();
    },
  });
  const withdraw = useMutation({
    mutationFn: ({ item, reason }: { item: ServiceItem; reason: string }) =>
      withdrawRequest(item.id, reason),
    onSuccess: () => {
      toast('Request withdrawn.', 'success');
      setWithdrawing(null);
      refresh();
    },
  });

  const needle = q.trim().toLowerCase();
  const all = (list.data ?? []).filter(
    (i) =>
      !needle || [i.patientName, i.patientUhid, i.name].join(' ').toLowerCase().includes(needle),
  );
  const count = (t: Tab) => all.filter(IN_TAB[t]).length;
  const rows = all.filter(IN_TAB[tab]);

  const actionFor = (i: ServiceItem) => {
    if (tab === 'ready' && canWork) {
      return (
        <Button
          variant="primary"
          size="sm"
          onClick={() => {
            done.reset();
            setDoing(i);
          }}
        >
          <Check aria-hidden="true" />
          Mark done
        </Button>
      );
    }
    if (tab === 'req' && canRequest) {
      return (
        <Button
          variant="ghost"
          size="sm"
          onClick={() => {
            withdraw.reset();
            setWithdrawing(i);
          }}
        >
          <Undo2 aria-hidden="true" />
          Withdraw
        </Button>
      );
    }
    if (tab === 'req' && canBill) {
      return (
        <Link className="btn btn-primary btn-sm" to="/billing/new">
          Bill now
        </Link>
      );
    }
    return null;
  };

  return (
    <>
      <PageHeader
        subtitle={
          <>
            Perform procedures only once cleared as <strong>Ready</strong> on billing or credit.
            Raise a doctor request for new bedside advice.
          </>
        }
        actions={
          canRequest ? (
            <Button
              variant="primary"
              onClick={() => {
                setRequesting(true);
              }}
            >
              <ClipboardPlus aria-hidden="true" />
              Doctor Request
            </Button>
          ) : null
        }
      />
      <section className="inv-zones" aria-label="Service counter overview">
        <ZoneCard
          icon="opQueue"
          tone={count('ready') ? 'warn' : 'ok'}
          label="Ready to Perform"
          value={count('ready')}
          sub="Paid or credit approved"
          active={tab === 'ready'}
          onSelect={() => {
            setTab('ready');
          }}
        />
        <ZoneCard
          icon="closing"
          tone="info"
          label="Waiting Payment"
          value={count('hold')}
          sub="Billed, payment pending"
          active={tab === 'hold'}
          onSelect={() => {
            setTab('hold');
          }}
        />
        <ZoneCard
          icon="requests"
          tone={count('req') ? 'danger' : 'ok'}
          label="Advised, Not Billed"
          value={count('req')}
          sub="Send patient to main counter"
          active={tab === 'req'}
          onSelect={() => {
            setTab('req');
          }}
        />
        <ZoneCard
          icon="catalog"
          tone="teal"
          label="Done Today"
          value={count('done')}
          sub="Completed services"
          active={tab === 'done'}
          onSelect={() => {
            setTab('done');
          }}
        />
      </section>
      <section className="inv-workbench card">
        <div className="toolbar inv-toolbar">
          <div className="search">
            <Search aria-hidden="true" />
            <input
              className="input"
              type="search"
              aria-label="Search services"
              placeholder="Search patient, Patient ID or procedure…"
              value={q}
              onChange={(e) => {
                setQ(e.target.value);
              }}
            />
          </div>
        </div>
        {list.error ? (
          <Alert tone="danger">{errorText(list.error, 'Could not load the service list.')}</Alert>
        ) : !list.data ? (
          <Spinner dark />
        ) : rows.length ? (
          <div className="work-list">
            {rows.map((i) => (
              <ServiceRow key={i.id} item={i} action={actionFor(i)} />
            ))}
          </div>
        ) : (
          <EmptyState icon={CheckCircle2} title="Nothing here">
            {tab === 'ready' ? 'Billed services appear here automatically.' : null}
          </EmptyState>
        )}
      </section>

      {requesting ? (
        <RequestServicesDialog
          onClose={() => {
            setRequesting(false);
          }}
        />
      ) : null}
      {doing ? (
        <Modal
          title={`Mark done — ${doing.name}`}
          subtitle={doing.patientName}
          size="sm"
          onClose={() => {
            setDoing(null);
          }}
          footer={
            <>
              <Button
                variant="secondary"
                onClick={() => {
                  setDoing(null);
                }}
              >
                Cancel
              </Button>
              <Button
                variant="primary"
                busy={done.isPending}
                onClick={() => {
                  done.mutate(doing);
                }}
              >
                <Check aria-hidden="true" />
                Done
              </Button>
            </>
          }
        >
          {done.error ? (
            <Alert tone="danger">{errorText(done.error, 'Could not mark it done.')}</Alert>
          ) : null}
          <div className="field">
            <label htmlFor="svc-notes">Notes / findings</label>
            <textarea
              id="svc-notes"
              className="input"
              rows={3}
              maxLength={300}
              placeholder="e.g. Done, patient stable"
              value={notes}
              onChange={(e) => {
                setNotes(e.target.value);
              }}
            />
          </div>
        </Modal>
      ) : null}
      {withdrawing ? (
        <ConfirmDialog
          title="Withdraw request?"
          message="Use this only if the doctor cancelled the service."
          confirmLabel="Withdraw"
          tone="danger"
          reasonLabel="Reason"
          busy={withdraw.isPending}
          error={withdraw.error ? errorText(withdraw.error, 'Could not withdraw it.') : undefined}
          onConfirm={(reason) => {
            withdraw.mutate({ item: withdrawing, reason });
          }}
          onCancel={() => {
            setWithdrawing(null);
          }}
        />
      ) : null}
    </>
  );
}
