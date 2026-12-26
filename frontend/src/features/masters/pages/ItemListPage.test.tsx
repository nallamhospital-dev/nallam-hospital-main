import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { ItemListPage } from './ItemListPage';

const item = {
  id: 1,
  code: 'MED-0001',
  itemType: 'MEDICINE',
  brandName: 'Dolo 650',
  genericName: 'Paracetamol',
  composition: 'Paracetamol IP 650 mg',
  strength: '650 mg',
  form: 'Tablet',
  manufacturer: 'Micro Labs',
  category: 'Analgesic',
  unit: 'Strip',
  packSize: '15 tablets/strip',
  purchaseUnit: null,
  conversion: 1,
  hsnCode: '3004',
  gstPct: '12.00',
  reorderLevel: '20.000',
  minStockLevel: '10.000',
  storage: null,
  barcode: null,
  active: true,
  version: 0,
};
const page = (rows: unknown[]) => ({
  status: 200,
  body: {
    rows,
    total: rows.length,
    page: 0,
    size: 25,
    activeByType: { MEDICINE: 1 },
    categories: ['Analgesic'],
    forms: ['Tablet'],
  },
});
const LIST = 'GET /api/v1/masters/items?active=true&page=0';

describe('ItemListPage', () => {
  it('lets the store add an item and shows a duplicate refusal', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['medicine.view', 'medicine.manage'] }),
      },
      [LIST]: page([item]),
      'POST /api/v1/masters/items': apiError(409, 'NAME_TAKEN', 'Dolo 650 650 mg already exists.'),
    });
    renderRoutes([{ path: '/medicines', element: <ItemListPage /> }], '/medicines');
    expect(await screen.findByText('MED-0001')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: /Add item/ }));
    await userEvent.type(screen.getByLabelText(/Brand Name/), 'Dolo 650');
    await userEvent.type(screen.getByLabelText(/Generic Name/), 'Paracetamol');
    await userEvent.type(screen.getByLabelText(/Strength/), '650 mg');
    await userEvent.type(screen.getByLabelText(/Manufacturer/), 'Micro Labs');
    await userEvent.clear(screen.getByLabelText(/Reorder Level/));
    await userEvent.click(
      screen.getAllByRole('button', { name: /Add item/ }).at(-1) as HTMLElement,
    );
    expect(await screen.findByText('Dolo 650 650 mg already exists.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toMatchObject({
      itemType: 'MEDICINE',
      brandName: 'Dolo 650',
      gstPct: '12',
      reorderLevel: '0',
    });
  });

  it('asks a general item for no generic name and filters by type', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['medicine.view', 'medicine.manage'] }),
      },
      [LIST]: page([item]),
      'GET /api/v1/masters/items?type=GENERAL&active=true&page=0': page([]),
    });
    renderRoutes([{ path: '/medicines', element: <ItemListPage /> }], '/medicines');
    await screen.findByText('MED-0001');
    await userEvent.click(screen.getByRole('tab', { name: /General items/ }));
    expect(await screen.findByText('No items found')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Add item/ }));
    expect(screen.getByLabelText(/Item name/)).toBeInTheDocument();
    expect(screen.queryByLabelText(/Generic Name/)).not.toBeInTheDocument();
    await waitFor(() => {
      expect(calls.some((c) => c.path.includes('type=GENERAL'))).toBe(true);
    });
  });

  it('is read-only for pharmacy staff', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['medicine.view'] }) },
      [LIST]: page([item]),
    });
    renderRoutes([{ path: '/medicines', element: <ItemListPage /> }], '/medicines');
    expect(await screen.findByText('MED-0001')).toBeInTheDocument();
    expect(screen.getByText('Read-only')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Add item/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit Dolo 650' })).not.toBeInTheDocument();
  });
});
