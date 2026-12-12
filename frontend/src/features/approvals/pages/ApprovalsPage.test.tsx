import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { ApprovalsPage } from './ApprovalsPage';

const item = {
  id: 5,
  type: 'DISCOUNT',
  typeLabel: 'Discount above limit',
  refType: 'OP_BILL',
  refId: 42,
  refLabel: 'OP-00042',
  amount: 350,
  pct: 15,
  reason: 'Staff family member',
  snapshot: { billTotal: '2333.00' },
  requestedBy: 'Kavya Ramesh',
  requestedAt: '2026-12-13T09:00:00',
  version: 0,
};
const inbox = {
  items: [item],
  totalAmount: 350,
  types: [{ type: 'DISCOUNT', label: 'Discount above limit', count: 1 }],
};
const empty = { items: [], totalAmount: 0, types: [] };
const routes = [{ path: '/approvals', element: <ApprovalsPage /> }];
const me = { status: 200, body: aUser({ permissions: ['approvals.view', 'discount.approve'] }) };

describe('ApprovalsPage', () => {
  it('lists what waits and approves one after review', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/approvals': [
        { status: 200, body: inbox },
        { status: 200, body: empty },
      ],
      'POST /api/v1/approvals/5/approve': { status: 204 },
    });
    renderRoutes(routes, '/approvals');
    await userEvent.click(
      await screen.findByRole('button', { name: /Discount above limit · OP-00042/ }),
    );
    expect(screen.getByText('Staff family member', { selector: 'strong' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /^Approve$/ }));
    expect(await screen.findByText('All caught up')).toBeInTheDocument();
    const post = calls.find((c) => c.path === '/api/v1/approvals/5/approve');
    expect(post?.body).toEqual({ version: 0, note: '' });
  });

  it('shows the server refusal when a reject has no reason', async () => {
    fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/approvals': { status: 200, body: inbox },
      'POST /api/v1/approvals/5/reject': apiError(
        422,
        'REJECT_REASON',
        'Say why you reject it; the requester will see it.',
      ),
    });
    renderRoutes(routes, '/approvals');
    await userEvent.click(await screen.findByRole('button', { name: /OP-00042/ }));
    await userEvent.click(screen.getByRole('button', { name: /Reject/ }));
    expect(await screen.findByText(/Say why you reject it/)).toBeInTheDocument();
  });
});
