import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { renderRoutes } from '@/test/renderApp';
import { AuditLogPage } from './AuditLogPage';

const day = (offset: number) =>
  new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' }).format(
    new Date(Date.now() - offset * 86_400_000),
  );

const row = {
  id: 41,
  at: '2026-12-12T09:15:00',
  userId: 3,
  username: 'nurse1',
  fullName: 'Revathi S',
  action: 'USER_SIGNED_IN',
  entity: 'USER',
  entityId: '3',
  details: null,
  ip: '10.0.0.7',
  workstation: null,
};

describe('AuditLogPage', () => {
  it('lists the last week, filters by user on the server and links the export', async () => {
    const base = `from=${day(6)}&to=${day(0)}`;
    const calls = fakeServer({
      'GET /api/v1/audit-logs/choices': {
        status: 200,
        body: {
          users: [{ id: 3, username: 'nurse1', fullName: 'Revathi S' }],
          actions: ['USER_SIGNED_IN'],
          entities: ['USER'],
        },
      },
      'GET /api/v1/audit-logs/chain': {
        status: 200,
        body: { verified: true, firstBrokenId: null },
      },
      [`GET /api/v1/audit-logs?${base}&page=0`]: {
        status: 200,
        body: { rows: [row], total: 1, page: 0, size: 50 },
      },
      [`GET /api/v1/audit-logs?${base}&userId=3&page=0`]: {
        status: 200,
        body: { rows: [], total: 0, page: 0, size: 50 },
      },
    });
    renderRoutes([{ path: '/audit', element: <AuditLogPage /> }], '/audit');

    expect(await screen.findByText('USER SIGNED IN')).toBeInTheDocument();
    expect(screen.getByText('Chain verified')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Export CSV/ })).toHaveAttribute(
      'href',
      `/api/v1/audit-logs?${base}&format=csv`,
    );

    await userEvent.selectOptions(screen.getByLabelText('User'), '3');
    expect(await screen.findByText('No audit entries')).toBeInTheDocument();
    await waitFor(() => {
      expect(calls.some((c) => c.path.includes('userId=3'))).toBe(true);
    });
  });

  it('warns loudly when the chain is broken', async () => {
    fakeServer({
      'GET /api/v1/audit-logs/choices': {
        status: 200,
        body: { users: [], actions: [], entities: [] },
      },
      'GET /api/v1/audit-logs/chain': { status: 200, body: { verified: false, firstBrokenId: 17 } },
    });
    renderRoutes([{ path: '/audit', element: <AuditLogPage /> }], '/audit');
    expect(await screen.findByText(/chain is broken at entry 17/)).toBeInTheDocument();
  });
});
