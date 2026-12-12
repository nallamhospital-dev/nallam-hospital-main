import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aBill } from '../fixtures';
import { BillPage } from './BillPage';

describe('BillPage', () => {
  it('collects the balance of an unpaid bill', async () => {
    const unpaid = aBill({ status: 'UNPAID', paid: 0, balance: 500, payments: [] });
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['hbill.view', 'hbill.collect', 'hbill.cancel.request'] }),
      },
      'GET /api/v1/bills/7': [
        { status: 200, body: unpaid },
        { status: 200, body: aBill() },
      ],
      'POST /api/v1/bills/7/payments': { status: 200, body: aBill() },
    });
    renderRoutes([{ path: '/billing/bills/:id', element: <BillPage /> }], '/billing/bills/7');
    await userEvent.click(await screen.findByRole('button', { name: /Collect ₹500.00/ }));
    await userEvent.click(screen.getByRole('button', { name: 'UPI' }));
    await userEvent.type(screen.getByLabelText('Transaction reference'), 'UPI-88213');
    await userEvent.click(
      screen.getAllByRole('button', { name: /Collect ₹500.00/ }).at(-1) as HTMLElement,
    );
    await vi.waitFor(() => {
      expect(screen.queryByRole('button', { name: /Collect ₹500.00/ })).toBeNull();
    });
    expect(screen.getByText('RCT-2026-000142')).toBeInTheDocument();
    const post = calls.find((c) => c.path === '/api/v1/bills/7/payments');
    expect(post?.body).toEqual({
      payment: [{ mode: 'UPI', amount: '500.00', reference: 'UPI-88213' }],
    });
  });

  it('pays an approved refund back', async () => {
    const due = aBill({ status: 'REFUND_DUE', balance: 0 });
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['hbill.view', 'hbill.collect'] }),
      },
      'GET /api/v1/bills/7': [
        { status: 200, body: due },
        { status: 200, body: aBill({ status: 'CANCELLED', refunded: 500 }) },
      ],
      'POST /api/v1/bills/7/refund': {
        status: 200,
        body: aBill({ status: 'CANCELLED', refunded: 500 }),
      },
    });
    renderRoutes([{ path: '/billing/bills/:id', element: <BillPage /> }], '/billing/bills/7');
    await userEvent.click(await screen.findByRole('button', { name: /Pay refund ₹500.00/ }));
    await userEvent.click(
      screen.getAllByRole('button', { name: /Pay refund ₹500.00/ }).at(-1) as HTMLElement,
    );
    expect(await screen.findByText('Cancelled')).toBeInTheDocument();
    const post = calls.find((c) => c.path === '/api/v1/bills/7/refund');
    expect(post?.body).toEqual({ payment: [{ mode: 'CASH', amount: '500.00' }] });
  });
});
