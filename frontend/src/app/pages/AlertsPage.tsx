import { ArrowRight, BellOff, CheckCheck, CircleCheck } from 'lucide-react';
import { useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { notificationLink } from '@/shared/api/notifications';
import { hasPermission, useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useInbox, useMarkAllRead, useMarkRead } from '@/shared/hooks/useNotifications';
import { useToast } from '@/shared/hooks/useToast';
import { formatDateTime } from '@/shared/lib/format';
import { Button } from '@/shared/ui/Button';
import { EmptyState } from '@/shared/ui/EmptyState';
import { PageHeader } from '@/shared/ui/PageHeader';
import { SeverityIcon } from '@/shared/ui/SeverityIcon';

type Tab = 'alerts' | 'tasks' | 'notifications';

/**
 * Alerts (demo alerts.js). Live alerts and tasks come from the modules (01-platform §3); until a
 * module adds a source those two tabs are empty. Notifications are the bell's full list.
 */
export function AlertsPage() {
  const [params, setParams] = useSearchParams();
  const tab: Tab =
    params.get('tab') === 'notifications' || params.get('tab') === 'tasks'
      ? (params.get('tab') as Tab)
      : 'alerts';
  const inbox = useInbox();
  const unread = inbox.data?.unread ?? 0;

  const tabs: { id: Tab; label: string; count: number }[] = [
    { id: 'alerts', label: 'Live Alerts', count: 0 },
    { id: 'tasks', label: 'My Tasks', count: 0 },
    { id: 'notifications', label: 'Notifications', count: unread },
  ];

  return (
    <>
      <PageHeader subtitle="Live exceptions and workflow messages scoped to your role. Acknowledge tasks cleanly once handled." />
      <section className="inv-workbench card">
        <div className="inv-seg-header">
          <div className="inv-seg-tabs" role="tablist">
            {tabs.map((t) => (
              <button
                key={t.id}
                type="button"
                role="tab"
                aria-selected={tab === t.id}
                className={tab === t.id ? 'inv-seg-tab active' : 'inv-seg-tab'}
                onClick={() => {
                  setParams(t.id === 'alerts' ? {} : { tab: t.id });
                }}
              >
                {t.label} <span className="inv-cnt">{t.count}</span>
              </button>
            ))}
          </div>
        </div>
        {tab === 'notifications' ? (
          <NotificationsList />
        ) : (
          <EmptyState icon={CircleCheck} title="No alerts">
            Nothing needs attention right now.
          </EmptyState>
        )}
      </section>
    </>
  );
}

function NotificationsList() {
  const me = useCurrentUser().data;
  const toast = useToast();
  const [unreadOnly, setUnreadOnly] = useState(false);
  const inbox = useInbox();
  const markRead = useMarkRead();
  const markAll = useMarkAllRead();
  const list = (inbox.data?.items ?? []).filter((n) => !unreadOnly || !n.read);

  return (
    <>
      <div className="toolbar inv-toolbar">
        <label className="check small">
          <input
            type="checkbox"
            checked={unreadOnly}
            onChange={(e) => {
              setUnreadOnly(e.target.checked);
            }}
          />{' '}
          Unread only
        </label>
        <span className="spacer" />
        {me && hasPermission(me, 'alerts.all') ? (
          <span className="tag tag-purple">Owner view — all notifications</span>
        ) : null}
        <Button
          size="sm"
          onClick={() => {
            markAll.mutate(undefined, {
              onSuccess: () => {
                toast('All notifications marked as read.', 'info');
              },
            });
          }}
        >
          <CheckCheck aria-hidden="true" />
          Mark all as read
        </Button>
      </div>
      <div className="np-list np-list-full">
        {list.length ? (
          list.map((n) => {
            const link = notificationLink(n);
            return (
              <div key={n.id} className={n.read ? 'np-item np-row' : 'np-item np-row unread'}>
                <SeverityIcon severity={n.severity} />
                <div className="grow">
                  <strong>{n.title}</strong>
                  <p className="np-full">{n.message}</p>
                  <small>
                    {formatDateTime(n.createdAt)}
                    {n.performedBy ? ` · performed by ${n.performedBy}` : ''}
                  </small>
                </div>
                <div className="row">
                  {link ? (
                    <Link
                      className="btn btn-secondary btn-sm"
                      to={link}
                      onClick={() => {
                        if (!n.read) markRead.mutate(n.id);
                      }}
                    >
                      Open <ArrowRight aria-hidden="true" />
                    </Link>
                  ) : null}
                  {n.read ? (
                    <span className="muted small">Read</span>
                  ) : (
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={() => {
                        markRead.mutate(n.id);
                      }}
                    >
                      Mark read
                    </Button>
                  )}
                </div>
              </div>
            );
          })
        ) : (
          <EmptyState icon={BellOff} title="No notifications" />
        )}
      </div>
    </>
  );
}
