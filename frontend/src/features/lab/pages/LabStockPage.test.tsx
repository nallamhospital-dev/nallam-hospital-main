import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { type LabItem, type LabRequest, type Shelf, suggestedPacks } from '../stock';
import { LabStockPage } from './LabStockPage';

const item: LabItem = {
  id: 5,
  code: 'MED-0005',
  name: 'CBC reagent',
  kind: 'REAGENT',
  unit: 'test',
  packLabel: 'kit',
  packSize: 50,
  storage: 'COLD',
  openDays: 30,
  askLevel: 20,
  keepLevel: 120,
  storeMin: 0,
  gstPct: 12,
  container: null,
  active: true,
  version: 0,
};
const shelf = (over: Partial<Shelf>): Shelf => ({
  item,
  qty: 10,
  unrecorded: 0,
  lots: [
    {
      batchId: 9,
      batchNo: 'LOT1',
      expiryDate: '2027-06-01',
      qty: 10,
      expired: false,
      expiring: false,
      quarantined: false,
    },
  ],
  openUseBy: null,
  open: false,
  openPast: false,
  lastCounted: null,
  ...over,
});
const request: LabRequest = {
  id: 3,
  requestNo: 'REQ-1',
  placeCode: 'LAB',
  status: 'ISSUED',
  note: null,
  answer: null,
  requestedAt: '2026-12-30T10:00:00',
  requestedBy: 'Lab One',
  mine: true,
  lines: [{ itemId: 5, itemName: 'CBC reagent', unit: 'test', askedQty: 100 }],
  issued: [
    { batchId: 9, itemName: 'CBC reagent', batchNo: 'LOT1', issuedQty: 100, receivedQty: null },
  ],
};
const lab = {
  status: 200,
  body: aUser({ permissions: ['lab.view', 'lab.work', 'lab.kits', 'stock.request'] }),
};
const routes = [{ path: '/', element: <LabStockPage /> }];

describe('LabStockPage', () => {
  it('suggests packs that fill up to the keep level, less what is coming', () => {
    expect(suggestedPacks(shelf({}), 0)).toBe(3);
    expect(suggestedPacks(shelf({ qty: -5 }), 0)).toBe(3);
    expect(suggestedPacks(shelf({}), 100)).toBe(0);
    expect(suggestedPacks(shelf({ qty: 21 }), 0)).toBe(0);
  });

  it('sends the suggested request in units', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': lab,
      'GET /api/v1/lab/stock': { status: 200, body: [shelf({ qty: 10, unrecorded: 2 })] },
      'GET /api/v1/store/requests': { status: 200, body: [] },
      'POST /api/v1/store/requests': { status: 201, body: request },
    });
    renderRoutes(routes, '/');
    expect(await screen.findByText('2 used without stock on record')).toBeInTheDocument();
    await userEvent.click(await screen.findByRole('button', { name: 'Ask the store' }));
    expect(screen.getByLabelText('Packs of CBC reagent')).toHaveValue('3');
    await userEvent.click(screen.getByRole('button', { name: 'Send request' }));
    expect(await screen.findByText('Request sent to the store.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toEqual({
      place: 'LAB',
      lines: [{ itemId: 5, qty: 150 }],
      note: '',
    });
  });

  it('confirms a delivery with what really arrived', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': lab,
      'GET /api/v1/lab/stock': { status: 200, body: [shelf({})] },
      'GET /api/v1/store/requests': { status: 200, body: [request] },
      'POST /api/v1/store/requests/3/receive': { status: 200, body: request },
    });
    renderRoutes(routes, '/');
    await userEvent.click(await screen.findByRole('button', { name: 'Requests & receiving' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Receive' }));
    const got = screen.getByLabelText('Received of CBC reagent LOT1');
    await userEvent.clear(got);
    await userEvent.type(got, '90');
    expect(screen.getByText(/Less than sent/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Confirm received' }));
    expect(await screen.findByText('Delivery confirmed.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toEqual({
      lines: [{ batchId: 9, qty: 90 }],
    });
  });

  it('counts blind: the record is not shown while counting', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': lab,
      'GET /api/v1/lab/stock': { status: 200, body: [shelf({ qty: 77 })] },
      'GET /api/v1/store/requests': { status: 200, body: [] },
      'GET /api/v1/lab/stock/counts': { status: 200, body: [] },
      'POST /api/v1/lab/stock/counts': { status: 200, body: [] },
    });
    renderRoutes(routes, '/');
    await userEvent.click(await screen.findByRole('button', { name: 'Counts' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Count the shelf' }));
    expect(screen.queryByText(/77/)).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Submit count' })).toBeDisabled();
    await userEvent.type(screen.getByLabelText('Counted CBC reagent'), '70');
    await userEvent.click(screen.getByRole('button', { name: 'Submit count (1)' }));
    expect(await screen.findByText('Count saved.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toEqual({
      lines: [{ itemId: 5, qty: 70 }],
    });
  });

  it('lets an administrator look but not work the stock', async () => {
    fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['lab.view', 'lab.kits', 'labtest.manage'] }),
      },
      'GET /api/v1/lab/stock': { status: 200, body: [shelf({})] },
    });
    renderRoutes(routes, '/');
    expect(await screen.findByText('CBC reagent')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Record use' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Items' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Used vs billed' })).not.toBeInTheDocument();
  });
});
