import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { PharmacySalePage } from './PharmacySalePage';

const routes = [
  { path: '/pharmacy/bill', element: <PharmacySalePage /> },
  { path: '/pharmacy/print/:id', element: <p>Print page</p> },
];
const shelf = {
  status: 200,
  body: [
    {
      itemId: 11,
      code: 'MED-PCM',
      name: 'Paracetamol 500',
      unit: 'TAB',
      gstPct: 12,
      available: 30,
      batches: [
        {
          batchId: 1,
          batchNo: 'B-SOON',
          expiryDate: '2027-03-01',
          mrp: 5.6,
          qty: 5,
          expiringSoon: false,
        },
        {
          batchId: 2,
          batchNo: 'B-LATE',
          expiryDate: '2027-12-01',
          mrp: 6,
          qty: 25,
          expiringSoon: false,
        },
      ],
    },
  ],
};

describe('PharmacySalePage', () => {
  it('sells to a walk-in, first expiry first, and asks for full payment', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['pharmacy.bill'] }) },
      'GET /api/v1/pharmacy/shelf?q=para': shelf,
      'POST /api/v1/pharmacy/sales': { status: 201, body: { id: 9, billNo: 'NH-PH-A000009' } },
    });
    renderRoutes(routes, '/pharmacy/bill');
    await userEvent.click(await screen.findByRole('button', { name: 'Walk-in' }));
    await userEvent.type(screen.getByLabelText(/Name/), 'Walk in customer');
    await userEvent.type(screen.getByLabelText('Find medicine'), 'para');
    await userEvent.click(await screen.findByRole('button', { name: /Paracetamol 500/ }));
    const qty = screen.getByLabelText('Quantity of Paracetamol 500');
    await userEvent.tripleClick(qty);
    await userEvent.keyboard('7');
    expect(screen.queryByRole('checkbox', { name: 'Collect now' })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Collect & print/ }));
    expect(await screen.findByText('Print page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/pharmacy/sales');
    expect(post?.body).toMatchObject({
      customerName: 'Walk in customer',
      lines: [{ itemId: 11, qty: 7 }],
      payment: [{ mode: 'CASH', amount: '40.00' }],
    });
  });

  it('says before the bill is made that the shift is not started', async () => {
    fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['pharmacy.bill', 'shift.own'] }),
      },
      'GET /api/v1/shifts/current': { status: 200, body: { shift: null, pendingHandover: null } },
    });
    renderRoutes(routes, '/pharmacy/bill');
    expect(await screen.findByText('Your shift is not started.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Start your shift' })).toHaveAttribute(
      'href',
      '/shifts',
    );
  });
});
