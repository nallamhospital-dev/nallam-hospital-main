import { screen } from '@testing-library/react';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { GrnPage } from './GrnPage';
import { MyStockPage } from './MyStockPage';
import { PharmacyStockPage } from './StoreStockPage';

describe('Stock shelves', () => {
  it('shows the pharmacy shelf with stopped items and what is still usable', async () => {
    fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['inventory.view', 'pharmacy.bill', 'stock.request'] }),
      },
      'GET /api/v1/store/shelf/PHARMACY': {
        status: 200,
        body: {
          place: 'Pharmacy',
          waitingBills: 0,
          items: [
            {
              itemId: 9,
              code: 'MED-1',
              name: 'Allegra 180',
              type: 'MEDICINE',
              unit: 'TAB',
              active: false,
              qty: 120,
              usable: 10,
              reorderLevel: 20,
              nearestExpiry: '2020-01-31',
              low: true,
              out: false,
              expiring: false,
              expired: true,
              batches: [],
            },
          ],
        },
      },
    });
    renderRoutes([{ path: '/pharmacy/stock', element: <PharmacyStockPage /> }], '/pharmacy/stock');
    expect(await screen.findByText('Allegra 180')).toBeInTheDocument();
    expect(screen.getByText('10 usable')).toBeInTheDocument();
    expect(screen.getByText('Stopped')).toBeInTheDocument();
    expect(screen.getByText('Low')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Ask the store' })).toBeInTheDocument();
  });

  it('sends someone without a ward from Department Stock to the shelves they may see', async () => {
    fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['inventory.view', 'stock.request'] }),
      },
      'GET /api/v1/store/my-places': { status: 200, body: [] },
    });
    renderRoutes([{ path: '/my-stock', element: <MyStockPage /> }], '/my-stock');
    expect(await screen.findByText('You are not in a ward or department yet')).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: 'Open Store Stock' })).toHaveAttribute(
      'href',
      '/store/stock',
    );
    expect(screen.getByRole('link', { name: 'Open Pharmacy Stock' })).toBeInTheDocument();
    expect(screen.getByText(/Ask the Super Admin to add you/)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Stock places' })).not.toBeInTheDocument();
  });

  it('shows whoever manages settings where to add ward staff', async () => {
    fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['inventory.view', 'stock.request', 'settings.manage'] }),
      },
      'GET /api/v1/store/my-places': { status: 200, body: [] },
    });
    renderRoutes([{ path: '/my-stock', element: <MyStockPage /> }], '/my-stock');
    expect(await screen.findByRole('link', { name: 'Stock places' })).toHaveAttribute(
      'href',
      '/settings/stock-places',
    );
  });

  it('calls a rejected bill rejected', async () => {
    fakeServer({
      'GET /api/v1/store/grns/8': {
        status: 200,
        body: {
          id: 8,
          grnNo: 'GRN-2026-0005',
          supplier: 'QA Medicals',
          invoiceNo: 'INV-3',
          invoiceDate: '2026-12-26',
          status: 'REJECTED',
          exceptions: 'Line 1: batch already expired',
          billTotal: null,
          billDiff: null,
          subtotal: 55,
          tax: 2.75,
          total: 57.75,
          docsNote: null,
          postedAt: null,
          createdBy: 'Store',
          lines: [
            {
              lineNo: 1,
              itemId: 9,
              itemName: 'Paracetamol 500mg',
              unit: 'TAB',
              batchNo: 'PCM01',
              mfgDate: null,
              expiryDate: '2026-01-31',
              invoiceQty: 11,
              receivedQty: 11,
              rate: 5,
              mrp: 6,
              gstPct: 5,
              gstAmount: 2.75,
              amount: 55,
            },
          ],
        },
      },
      'GET /api/v1/store/grns/8/documents': { status: 200, body: [] },
    });
    renderRoutes([{ path: '/grn/:id', element: <GrnPage /> }], '/grn/8');
    expect(await screen.findByText(/Rejected by the owner, nothing came/)).toBeInTheDocument();
    expect(screen.queryByText(/Waiting for the owner/)).not.toBeInTheDocument();
    expect(screen.getByRole('columnheader', { name: 'S No' })).toBeInTheDocument();
    expect(screen.getByRole('columnheader', { name: 'GST amount' })).toBeInTheDocument();
    expect(screen.getByRole('cell', { name: '₹2.75' })).toBeInTheDocument();
  });
});
