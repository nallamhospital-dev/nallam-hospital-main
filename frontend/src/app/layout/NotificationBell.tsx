import { ArrowRight, Bell, BellOff } from 'lucide-react';
import { Link } from 'react-router';
import { notificationLink } from '@/shared/api/notifications';
import { useInbox, useMarkAllRead, useMarkRead } from '@/shared/hooks/useNotifications';
import { formatRelative } from '@/shared/lib/format';
import { EmptyState } from '@/shared/ui/EmptyState';
import { SeverityIcon } from '@/shared/ui/SeverityIcon';
import { usePopover } from './usePopover';

/** The demo's bell and drawNotifPop(): the latest eight, unread first in colour. */
export function NotificationBell() {
  const { open, setOpen, wrapRef } = usePopover();
  const inbox = useInbox();
  const markRead = useMarkRead();
  const markAll = useMarkAllRead();
  const unread = inbox.data?.unread ?? 0;
  const items = inbox.data?.items.slice(0, 8) ?? [];

  return (
    <div className="pop-wrap" ref={wrapRef}>
      <button
        type="button"
        className="icon-btn"
        aria-label={unread ? `Notifications, ${String(unread)} unread` : 'Notifications'}
        aria-haspopup="dialog"
        aria-expanded={open}
        onClick={() => {
          setOpen(!open);
        }}
      >
        <Bell aria-hidden="true" />
        {unread ? <span className="bell-count">{unread > 99 ? '99+' : unread}</span> : null}
      </button>
      {open ? (
        <div className="popover notif-pop" role="dialog" aria-label="Notifications">
          <div className="np-head">
            <strong>Notifications</strong>
            <button
              type="button"
              className="link small"
              disabled={!unread}
              onClick={() => {
                markAll.mutate();
              }}
            >
              Mark all as read
            </button>
          </div>
          <div className="np-list">
            {items.length ? (
              items.map((n) => (
                <Link
                  key={n.id}
                  className={n.read ? 'np-item' : 'np-item unread'}
                  to={notificationLink(n) ?? '/alerts?tab=notifications'}
                  onClick={() => {
                    if (!n.read) markRead.mutate(n.id);
                    setOpen(false);
                  }}
                >
                  <SeverityIcon severity={n.severity} />
                  <div>
                    <strong>{n.title}</strong>
                    <p>{n.message}</p>
                    <small>
                      {formatRelative(n.createdAt)}
                      {n.performedBy ? ` · by ${n.performedBy}` : ''}
                    </small>
                  </div>
                </Link>
              ))
            ) : (
              <EmptyState icon={BellOff} title="No notifications" />
            )}
          </div>
          <Link
            className="np-foot"
            to="/alerts?tab=notifications"
            onClick={() => {
              setOpen(false);
            }}
          >
            View all notifications <ArrowRight aria-hidden="true" />
          </Link>
        </div>
      ) : null}
    </div>
  );
}
