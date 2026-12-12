import { screen } from '@testing-library/react';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aBill, profile } from '../fixtures';
import { BillPrintPage } from './BillPrintPage';

describe('BillPrintPage', () => {
  it('prints the bill grouped by section with totals in words and opens the print dialog', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['hbill.view'] }) },
      'GET /api/v1/bills/7': { status: 200, body: aBill() },
      'GET /api/v1/print-profile': profile,
    });
    const print = vi.spyOn(window, 'print').mockImplementation(() => undefined);
    renderRoutes(
      [{ path: '/billing/print/:id', element: <BillPrintPage /> }],
      '/billing/print/7?auto=1',
    );
    expect(await screen.findByText('BILL CUM RECEIPT')).toBeInTheDocument();
    expect(screen.getByText('Investigations')).toBeInTheDocument();
    expect(screen.getByText('Procedures')).toBeInTheDocument();
    expect(screen.getByText(/Rupees Five Hundred Only/)).toBeInTheDocument();
    expect(screen.getByText('Healthcare services are exempt from GST.')).toBeInTheDocument();
    expect(screen.getByText(/Cash Rs 500.00/)).toBeInTheDocument();
    await vi.waitFor(() => {
      expect(print).toHaveBeenCalledTimes(1);
    });
  });
});
