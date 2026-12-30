import { fireEvent, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { ReceiveStockPage } from './ReceiveStockPage';

const routes = [
  { path: '/grn/new', element: <ReceiveStockPage /> },
  { path: '/grn/:id', element: <p>GRN page</p> },
];

describe('ReceiveStockPage', () => {
  it('walks bill → items → check and posts the receipt', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['grn.create', 'grn.post'] }),
      },
      'GET /api/v1/store/suppliers': {
        status: 200,
        body: [{ id: 3, code: 'SUP-1', name: 'Hosur Pharma', type: 'ACTIVE', unit: '' }],
      },
      'GET /api/v1/store/items?q=para&receiving=true': {
        status: 200,
        body: [{ id: 9, code: 'MED-1', name: 'Paracetamol 500mg', type: 'MEDICINE', unit: 'TAB' }],
      },
      'GET /api/v1/store/items/prices?ids=9': {
        status: 200,
        body: [
          {
            itemId: 9,
            gstPct: 12,
            lastRate: 1.6,
            lastDate: '2026-11-02',
            lastSupplier: 'Salem Pharma',
          },
        ],
      },
      'POST /api/v1/store/grns': {
        status: 201,
        body: { id: 4, grnNo: 'GRN-2026-0001', status: 'POSTED', lines: [] },
      },
    });
    renderRoutes(routes, '/grn/new');
    await screen.findByRole('option', { name: 'Hosur Pharma' });
    await userEvent.selectOptions(screen.getByLabelText(/Supplier/), '3');
    await userEvent.type(screen.getByLabelText(/Invoice no/), 'INV-77');
    await userEvent.click(screen.getByRole('button', { name: /Next: Add Items/ }));
    await userEvent.type(screen.getByLabelText('Find item'), 'para');
    await userEvent.click(await screen.findByRole('button', { name: /Paracetamol 500mg/ }));
    await userEvent.type(screen.getByLabelText('Batch for Paracetamol 500mg'), 'pcm01');
    await userEvent.type(screen.getByLabelText('Expiry for Paracetamol 500mg'), '2028-06-30');
    await userEvent.type(screen.getByLabelText('Invoice qty for Paracetamol 500mg'), '100');
    await userEvent.type(screen.getByLabelText('Received qty for Paracetamol 500mg'), '100');
    await userEvent.type(screen.getByLabelText('Rate for Paracetamol 500mg'), '2');
    expect(await screen.findByText('1 price has changed')).toBeInTheDocument();
    expect(screen.getByText('▲ 25%')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Next: Check & Post/ }));
    expect(screen.getByText(/adds the stock to the Central Store at once/)).toBeInTheDocument();
    expect(screen.getByText('Salem Pharma')).toBeInTheDocument();
    const total = screen.getByLabelText(/Total printed on the supplier/);
    await userEvent.type(total, '224');
    expect(screen.getByText(/The total matches/)).toBeInTheDocument();
    await userEvent.clear(total);
    await userEvent.type(total, '1224');
    expect(screen.getByText('The total does not match.')).toBeInTheDocument();
    expect(screen.getByText(/₹1,000.00 more than these lines/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Post to Central Store/ }));
    expect(await screen.findByText('GRN page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/store/grns');
    expect(post?.body).toMatchObject({
      supplierId: 3,
      invoiceNo: 'INV-77',
      billTotal: '1224.00',
      lines: [
        {
          itemId: 9,
          batchNo: 'pcm01',
          expiryDate: '2028-06-30',
          invoiceQty: '100',
          receivedQty: '100',
          rate: '2',
        },
      ],
    });
  });

  it('imports a bill: choose once, add the new item, correct a date, then add everything', async () => {
    const option = (id: number, name: string) => ({
      id,
      code: `MED-${String(id)}`,
      name,
      type: 'MEDICINE',
      unit: 'Strip',
    });
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['grn.create', 'grn.post', 'medicine.manage'] }),
      },
      'GET /api/v1/store/suppliers': {
        status: 200,
        body: [{ id: 3, code: 'SUP-1', name: 'Hosur Pharma', type: 'ACTIVE', unit: '' }],
      },
      'POST /api/v1/masters/items/match': {
        status: 200,
        body: [
          { how: 'NAME', item: option(1, 'Dolo 650'), suggestions: [] },
          { how: null, item: null, suggestions: [option(2, 'Pan 40'), option(3, 'Pan D')] },
          { how: null, item: null, suggestions: [] },
          { how: null, item: null, suggestions: [] },
          { how: 'CODE', item: option(5, 'Azee 500'), suggestions: [] },
        ],
      },
      'POST /api/v1/masters/items/bulk': {
        status: 201,
        body: [
          { id: 9, code: 'MED-9', brandName: 'Zincovit Tablet', strength: 'x', unit: 'Strip' },
        ],
      },
      'PUT /api/v1/masters/suppliers/3/item-names': { status: 204 },
    });
    renderRoutes(routes, '/grn/new');
    await screen.findByRole('option', { name: 'Hosur Pharma' });
    await userEvent.selectOptions(screen.getByLabelText(/Supplier/), '3');
    await userEvent.type(screen.getByLabelText(/Invoice no/), 'INV-78');
    await userEvent.click(screen.getByRole('button', { name: /Next: Add Items/ }));
    const csv = [
      'Item,Batch,Mfg,Expiry,Qty,Rate (PTR Rs),MRP (Rs),Free',
      'Dolo 650 Tablet,B1,01/2026,01/2099,10,12.5,16,0',
      'Pantop Tablet,B2,01/2026,01/2099,10,12.5,16,0',
      'Zincovit Tablet,B3,01/2026,01/2099,10,12.5,16,0',
      'ZINCOVIT Tablet,B4,01/2026,01/2099,10,12.5,16,0',
      'Azee 500,B5,01/2098,01/2099,10,12.5,16,0',
    ].join('\n');
    await userEvent.upload(
      screen.getByLabelText('Import supplier bill'),
      new File([csv], 'bill.csv', { type: 'text/csv' }),
    );

    expect(await screen.findByText('1 of 5 items are ready')).toBeInTheDocument();
    expect(screen.getByText(/not used: Free/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Next: Check & Post/ })).toBeDisabled();
    await userEvent.click(screen.getByRole('button', { name: /Pan 40/ }));

    await userEvent.type(screen.getByLabelText('Strength for Zincovit Tablet'), 'x');
    await userEvent.type(screen.getByLabelText('Manufacturer for Zincovit Tablet'), 'Apex');
    await userEvent.selectOptions(screen.getByLabelText('GST % to fill'), '5');
    await userEvent.type(screen.getByLabelText('Reorder level to fill'), '20');
    await userEvent.click(screen.getByRole('button', { name: 'Fill blanks' }));
    await userEvent.click(screen.getByRole('button', { name: /Add 1 to Item List/ }));

    expect(await screen.findByText('4 of 5 items are ready')).toBeInTheDocument();
    expect(screen.getByText('This date is in the future')).toBeInTheDocument();
    await userEvent.clear(screen.getByLabelText('Mfg for Azee 500'));
    await userEvent.click(screen.getByRole('button', { name: 'Done with Azee 500' }));
    expect(screen.getByText('All 5 items are ready')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Add 5 to the bill/ }));

    expect(await screen.findByLabelText('Rate for Dolo 650')).toHaveValue(12.5);
    expect(screen.getByLabelText('Expiry for Pan 40')).toHaveValue('2099-01-31');
    expect(screen.getByRole('button', { name: /Next: Check & Post/ })).toBeEnabled();
    const bulk = calls.find((c) => c.path.endsWith('/items/bulk'));
    expect(bulk?.body).toMatchObject({
      items: [{ brandName: 'Zincovit Tablet', gstPct: '5', reorderLevel: '20', unit: 'Strip' }],
    });
    expect(calls.find((c) => c.method === 'PUT')?.body).toEqual({
      names: [
        { name: 'Pantop Tablet', itemId: 2 },
        { name: 'Zincovit Tablet', itemId: 9 },
        { name: 'ZINCOVIT Tablet', itemId: 9 },
      ],
    });
  });

  it('stops a received invoice and a future date, and asks before leaving', async () => {
    fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['grn.create', 'grn.post'] }),
      },
      'GET /api/v1/store/suppliers': {
        status: 200,
        body: [{ id: 3, code: 'SUP-1', name: 'Hosur Pharma', type: 'ACTIVE', unit: '' }],
      },
      'GET /api/v1/store/grns/invoice-check?supplierId=3&invoiceNo=INV-1': {
        status: 200,
        body: { received: true },
      },
    });
    const { router } = renderRoutes(routes, '/grn/new');
    await screen.findByRole('option', { name: 'Hosur Pharma' });
    await userEvent.selectOptions(screen.getByLabelText(/Supplier/), '3');
    await userEvent.type(screen.getByLabelText(/Invoice no/), 'INV-1');
    expect(await screen.findByText(/invoice is already received/)).toBeInTheDocument();
    const next = screen.getByRole('button', { name: /Next: Add Items/ });
    expect(next).toBeDisabled();
    await userEvent.type(screen.getByLabelText(/Invoice no/), '2');
    expect(next).toBeEnabled();
    fireEvent.change(screen.getByLabelText(/Invoice date/), { target: { value: '2099-01-01' } });
    expect(screen.getByText(/cannot be in the future/)).toBeInTheDocument();
    expect(next).toBeDisabled();

    void router.navigate('/grn/4');
    await userEvent.click(await screen.findByRole('button', { name: 'Stay here' }));
    expect(screen.queryByText('GRN page')).not.toBeInTheDocument();
    void router.navigate('/grn/4');
    await userEvent.click(await screen.findByRole('button', { name: 'Leave' }));
    expect(await screen.findByText('GRN page')).toBeInTheDocument();
  });
});
