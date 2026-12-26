import { screen } from '@testing-library/react';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aVisit } from '@/features/lab/fixtures';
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
    expect(screen.getByText('NH-OPD-A000087')).toBeInTheDocument();
    expect(screen.getByText('Investigations')).toBeInTheDocument();
    expect(screen.getByText('Procedures')).toBeInTheDocument();
    expect(screen.getByText(/Rupees Five Hundred Only/)).toBeInTheDocument();
    expect(screen.getByText('Healthcare services are exempt from GST.')).toBeInTheDocument();
    expect(screen.getByText(/Cash Rs 500.00/)).toBeInTheDocument();
    expect(screen.queryByText('Discount')).not.toBeInTheDocument();
    expect(screen.queryByText('Discount :')).not.toBeInTheDocument();
    await vi.waitFor(() => {
      expect(print).toHaveBeenCalledTimes(1);
    });
  });

  it('prints a bill saved before D-050 and D-051 with its old number and its discount', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['hbill.view'] }) },
      'GET /api/v1/bills/7': {
        status: 200,
        body: aBill({
          billNo: 'HB-2026-00087',
          discount: 50,
          discountReason: 'Senior citizen',
          net: 450,
          payable: 450,
        }),
      },
      'GET /api/v1/print-profile': profile,
    });
    renderRoutes([{ path: '/billing/print/:id', element: <BillPrintPage /> }], '/billing/print/7');
    expect(await screen.findByText(/\(Senior citizen\)/)).toBeInTheDocument();
    expect(screen.getByText('HB-2026-00087')).toBeInTheDocument();
    expect(screen.getByText('Discount')).toBeInTheDocument();
    expect(screen.getByText('Discount :')).toBeInTheDocument();
  });

  it('prints the SID, the lab token and when to collect the report', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['hbill.view'] }) },
      'GET /api/v1/bills/7': {
        status: 200,
        body: aBill({ requestedBy: 'DOCTOR', doctor: 'Dr. Rao', lab: aVisit() }),
      },
      'GET /api/v1/print-profile': profile,
    });
    renderRoutes([{ path: '/billing/print/:id', element: <BillPrintPage /> }], '/billing/print/7');
    expect(await screen.findByLabelText('Barcode 20002512')).toBeInTheDocument();
    expect(screen.getByText('Lab token: L-009')).toBeInTheDocument();
    expect(screen.getByText('Please collect your report on:')).toBeInTheDocument();
    expect(screen.getByText('Dr. Rao')).toBeInTheDocument();
  });
});
