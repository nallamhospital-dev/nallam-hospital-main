import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { BillingDeskPage } from './BillingDeskPage';

const row = (id: number, status: string, balance: number) => ({
  id,
  billNo: `NH-OPD-A00000${String(id)}`,
  kind: 'HOSPITAL',
  patientUhid: 'NH-UH-000123',
  patientName: `Patient ${String(id)}`,
  patientMobile: '9876543210',
  payable: 500,
  paid: 500 - balance,
  balance,
  status,
  createdAt: '2026-12-13T10:00:00',
  createdBy: 'Kavya',
});

describe('BillingDeskPage', () => {
  it('splits open bills into what to collect and what to pay back', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['hbill.collect'] }) },
      'GET /api/v1/bills/desk': {
        status: 200,
        body: [row(1, 'UNPAID', 500), row(2, 'PARTIALLY_PAID', 300), row(3, 'REFUND_DUE', 0)],
      },
    });
    renderRoutes([{ path: '/billing/desk', element: <BillingDeskPage /> }], '/billing/desk');
    expect(await screen.findByText('Patient 1')).toBeInTheDocument();
    expect(screen.getByText('Patient 2')).toBeInTheDocument();
    expect(screen.queryByText('Patient 3')).toBeNull();
    expect(screen.getByText('₹800.00 due')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Refunds to Pay/ }));
    expect(screen.getByText('Patient 3')).toBeInTheDocument();
    expect(screen.queryByText('Patient 1')).toBeNull();
  });
});
