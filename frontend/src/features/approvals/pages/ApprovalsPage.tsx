import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, CheckCircle2, ClipboardCheck, X } from 'lucide-react';
import { useState } from 'react';
import { ApiRequestError } from '@/shared/api/http';
import { formatRelative, formatRupees } from '@/shared/lib/format';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Modal } from '@/shared/ui/Modal';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { APPROVALS_KEY, decide, fetchInbox, type ApprovalItem } from '../api';

/** The pharmacy names its details by field; every other request already uses plain words. */
const DETAIL_LABEL: Record<string, string> = {
  billNo: 'Bill no.',
  returnNo: 'Return no.',
  lines: 'Items returned',
  paid: 'Paid so far',
};

/** Approve or reject one request, with the details the requester gave. */
function DecideModal({ item, onClose }: { item: ApprovalItem; onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [note, setNote] = useState('');
  const act = useMutation({
    mutationFn: (approve: boolean) => decide(item.id, approve, item.version, note),
    onSuccess: (_r, approve) => {
      toast(
        approve
          ? 'Approved. The requester has been told.'
          : 'Rejected. The requester has been told.',
        approve ? 'success' : 'warning',
      );
      void queryClient.invalidateQueries({ queryKey: APPROVALS_KEY });
      onClose();
    },
  });
  return (
    <Modal
      title={item.typeLabel}
      subtitle={`${item.refLabel ?? item.refType} · from ${item.requestedBy} · ${formatRelative(item.requestedAt)}`}
      onClose={onClose}
      footer={
        <>
          <Button
            variant="danger"
            busy={act.isPending}
            onClick={() => {
              act.mutate(false);
            }}
          >
            <X aria-hidden="true" />
            Reject
          </Button>
          <Button
            variant="primary"
            busy={act.isPending}
            onClick={() => {
              act.mutate(true);
            }}
          >
            <Check aria-hidden="true" />
            Approve
          </Button>
        </>
      }
    >
      {act.error ? (
        <Alert tone="danger">
          {act.error instanceof ApiRequestError
            ? act.error.message
            : 'The server could not be reached. Check the network and try again.'}
        </Alert>
      ) : null}
      <div className="close-check">
        {item.amount != null ? (
          <div className="kv total">
            <span>Amount</span>
            <strong>{formatRupees(item.amount)}</strong>
          </div>
        ) : null}
        {item.pct != null ? (
          <div className="kv">
            <span>Percent</span>
            <strong>{item.pct}%</strong>
          </div>
        ) : null}
        {Object.entries(item.snapshot).map(([k, v]) => (
          <div className="kv" key={k}>
            <span>{DETAIL_LABEL[k] ?? k}</span>
            <strong>{v}</strong>
          </div>
        ))}
        <div className="kv">
          <span>Reason</span>
          <strong>{item.reason}</strong>
        </div>
      </div>
      <div className="field mt-2">
        <label htmlFor="decision-note">Note (required when rejecting)</label>
        <input
          id="decision-note"
          className="input"
          maxLength={300}
          value={note}
          onChange={(e) => {
            setNote(e.target.value);
          }}
        />
      </div>
    </Modal>
  );
}

/** Approvals inbox (demo approvals.js): everything waiting for this person's sign-off. */
export function ApprovalsPage() {
  const query = useQuery({ queryKey: APPROVALS_KEY, queryFn: fetchInbox });
  const [tab, setTab] = useState('ALL');
  const [open, setOpen] = useState<ApprovalItem | null>(null);
  const inbox = query.data;
  const items = inbox?.items ?? [];
  const list = items.filter((i) => tab === 'ALL' || i.type === tab);

  return (
    <>
      <PageHeader subtitle="Every transaction waiting for owner or manager sign-off, oldest first. Open an item to review and approve or reject." />
      <section className="inv-zones" aria-label="Approvals overview">
        <ZoneCard
          icon="requests"
          tone={items.length ? 'warn' : 'ok'}
          label="Waiting Decision"
          value={items.length}
          sub={items.length ? 'Across all queues' : 'Queue clear'}
          active={tab === 'ALL'}
          onSelect={() => {
            setTab('ALL');
          }}
        />
        <ZoneCard
          icon="analytics"
          tone="teal"
          label="Pending Exposure"
          value={formatRupees(inbox?.totalAmount ?? 0)}
          sub="Combined approval value"
        />
        <ZoneCard
          icon="closing"
          tone="purple"
          label="Approval Streams"
          value={inbox?.types.length ?? 0}
          sub="Active categories"
        />
      </section>
      <section className="inv-workbench card">
        <div className="inv-seg-header">
          <div className="inv-seg-tabs" role="tablist" aria-label="Approval type">
            {[
              { id: 'ALL', label: 'All queues', count: items.length },
              ...(inbox?.types ?? []).map((t) => ({ id: t.type, label: t.label, count: t.count })),
            ].map((x) => (
              <button
                key={x.id}
                type="button"
                role="tab"
                aria-selected={tab === x.id}
                className={tab === x.id ? 'inv-seg-tab active' : 'inv-seg-tab'}
                onClick={() => {
                  setTab(x.id);
                }}
              >
                {x.label} <span className="inv-cnt">{x.count}</span>
              </button>
            ))}
          </div>
        </div>
        {query.isError ? (
          <Alert tone="danger">
            {query.error instanceof ApiRequestError
              ? query.error.message
              : 'The server could not be reached. Check the network and try again.'}
          </Alert>
        ) : !inbox ? (
          <Spinner dark />
        ) : list.length ? (
          <div className="todo-list">
            {list.map((a) => (
              <button
                key={a.id}
                type="button"
                className="todo"
                onClick={() => {
                  setOpen(a);
                }}
              >
                <span className="todo-ic sev-warning">
                  <ClipboardCheck aria-hidden="true" />
                </span>
                <span className="todo-txt">
                  <strong>
                    {a.typeLabel}
                    {a.refLabel ? ` · ${a.refLabel}` : ''}
                  </strong>
                  <small>{a.reason}</small>
                  <small>
                    From {a.requestedBy} · {formatRelative(a.requestedAt)}
                  </small>
                </span>
                {a.amount != null ? (
                  <span className="todo-amt mono">{formatRupees(a.amount)}</span>
                ) : null}
                <span className="btn btn-secondary btn-sm">Review</span>
              </button>
            ))}
          </div>
        ) : (
          <EmptyState icon={CheckCircle2} title="All caught up">
            There is nothing waiting for your approval.
          </EmptyState>
        )}
      </section>
      {open ? (
        <DecideModal
          item={open}
          onClose={() => {
            setOpen(null);
          }}
        />
      ) : null}
    </>
  );
}
