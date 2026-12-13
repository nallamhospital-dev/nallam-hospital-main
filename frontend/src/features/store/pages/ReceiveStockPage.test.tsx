import { screen } from '@testing-library/react';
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
      'GET /api/v1/store/items?q=para': {
        status: 200,
        body: [{ id: 9, code: 'MED-1', name: 'Paracetamol 500mg', type: 'MEDICINE', unit: 'TAB' }],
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
    await userEvent.click(screen.getByRole('button', { name: /Next: Check & Post/ }));
    expect(screen.getByText(/adds the stock to the Central Store at once/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Post to Central Store/ }));
    expect(await screen.findByText('GRN page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/store/grns');
    expect(post?.body).toMatchObject({
      supplierId: 3,
      invoiceNo: 'INV-77',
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
});
