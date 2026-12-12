import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { renderRoutes } from '@/test/renderApp';
import { NotificationBell } from './NotificationBell';

const inbox = {
  unread: 1,
  items: [
    {
      id: 7,
      type: 'ACCOUNT_LOCKED',
      severity: 'critical',
      title: 'Account locked: nurse1',
      message: 'Five wrong passwords in a row.',
      refType: 'USER',
      refId: '12',
      performedBy: null,
      createdAt: new Date().toISOString(),
      read: false,
    },
  ],
};

describe('NotificationBell', () => {
  it('shows the unread count, lists the latest and marks one read on open', async () => {
    const calls = fakeServer({
      'GET /api/v1/notifications?limit=50': { status: 200, body: inbox },
      'POST /api/v1/notifications/7/read': { status: 204 },
    });
    renderRoutes(
      [
        { path: '/', element: <NotificationBell /> },
        { path: '/users', element: <p>Users page</p> },
      ],
      '/',
    );
    const bell = await screen.findByRole('button', { name: 'Notifications, 1 unread' });
    expect(calls[0]?.headers.get('X-HMS-Background')).toBe('1');

    await userEvent.click(bell);
    expect(screen.getByText('just now')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('link', { name: /Account locked: nurse1/ }));

    expect(await screen.findByText('Users page')).toBeInTheDocument();
    await waitFor(() => {
      expect(
        calls.some((c) => c.method === 'POST' && c.path === '/api/v1/notifications/7/read'),
      ).toBe(true);
    });
  });

  it('says so when there is nothing', async () => {
    fakeServer({
      'GET /api/v1/notifications?limit=50': { status: 200, body: { unread: 0, items: [] } },
    });
    renderRoutes([{ path: '/', element: <NotificationBell /> }], '/');
    await userEvent.click(await screen.findByRole('button', { name: 'Notifications' }));
    expect(screen.getByText('No notifications')).toBeInTheDocument();
  });
});
