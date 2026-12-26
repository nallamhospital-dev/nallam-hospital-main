import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { TransfersPage } from './TransfersPage';

const shelf = {
  place: 'Central Store',
  waitingBills: 0,
  items: [
    {
      itemId: 9,
      code: 'MED-1',
      name: 'Paracetamol 500mg',
      type: 'MEDICINE',
      unit: 'TAB',
      active: true,
      qty: 100,
      usable: 100,
      reorderLevel: 20,
      nearestExpiry: '2028-06-30',
      low: false,
      out: false,
      expiring: false,
      expired: false,
      batches: [
        { batchId: 31, batchNo: 'PCM01', expiryDate: '2028-06-30', mrp: 5, rate: 2, qty: 100 },
      ],
    },
    {
      itemId: 10,
      code: 'MED-2',
      name: 'Cetirizine 10mg',
      type: 'MEDICINE',
      unit: 'TAB',
      active: true,
      qty: 30,
      usable: 0,
      reorderLevel: 0,
      nearestExpiry: '2020-01-31',
      low: false,
      out: false,
      expiring: false,
      expired: true,
      batches: [
        { batchId: 41, batchNo: 'OLD01', expiryDate: '2020-01-31', mrp: 5, rate: 2, qty: 10 },
        {
          batchId: 42,
          batchNo: 'HOLD01',
          expiryDate: '2099-01-31',
          mrp: 5,
          rate: 2,
          qty: 20,
          quarantined: true,
        },
      ],
    },
  ],
};

describe('TransfersPage', () => {
  it('shows what the pharmacy is short of and sends a batch across', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['store.transfer'] }) },
      'GET /api/v1/store/shelf/CENTRAL_STORE': { status: 200, body: shelf },
      'GET /api/v1/store/transfers/suggestions': {
        status: 200,
        body: [
          {
            itemId: 9,
            name: 'Paracetamol 500mg',
            unit: 'TAB',
            pharmacyQty: 4,
            reorderLevel: 20,
            storeQty: 100,
          },
        ],
      },
      'POST /api/v1/store/transfers': {
        status: 201,
        body: {
          id: 1,
          transferNo: 'TRF-2026-0001',
          from: 'Central Store',
          to: 'Pharmacy',
          note: null,
          at: '2026-12-13T10:00:00',
          by: 'Store',
          lines: [],
        },
      },
    });
    renderRoutes([{ path: '/transfers', element: <TransfersPage /> }], '/transfers');
    expect(await screen.findByText(/The pharmacy is low on 1 item/)).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Send Paracetamol 500mg batch PCM01'), '30');
    await userEvent.click(screen.getByRole('button', { name: /Send 1 line\(s\) to pharmacy/ }));
    expect(await screen.findByText(/TRF-2026-0001 sent to the pharmacy/)).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/store/transfers');
    expect(post?.body).toEqual({ lines: [{ batchId: 31, qty: 30 }], note: '' });
  });

  it('says why an expired or quarantined batch cannot be sent', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['store.transfer'] }) },
      'GET /api/v1/store/shelf/CENTRAL_STORE': { status: 200, body: shelf },
      'GET /api/v1/store/transfers/suggestions': { status: 200, body: [] },
    });
    renderRoutes([{ path: '/transfers', element: <TransfersPage /> }], '/transfers');
    expect(await screen.findByText('Expired')).toBeInTheDocument();
    expect(screen.getByText('Quarantined')).toBeInTheDocument();
    expect(screen.queryByLabelText(/Send Cetirizine/)).not.toBeInTheDocument();
    expect(screen.getAllByText('Cetirizine 10mg')).toHaveLength(2);
  });

  it('explains an empty store when a bill waits for the owner', async () => {
    fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['store.transfer', 'grn.view'] }),
      },
      'GET /api/v1/store/shelf/CENTRAL_STORE': {
        status: 200,
        body: { place: 'Central Store', waitingBills: 1, items: [] },
      },
      'GET /api/v1/store/transfers/suggestions': { status: 200, body: [] },
    });
    renderRoutes([{ path: '/transfers', element: <TransfersPage /> }], '/transfers');
    expect(await screen.findByText(/1 supplier bill is waiting/)).toBeInTheDocument();
    expect(screen.getByText('Nothing in the store to send')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'See Received Stock' })).toHaveAttribute(
      'href',
      '/grn',
    );
  });
});
