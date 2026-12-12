import { screen } from '@testing-library/react';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { ReceiptPage } from './ReceiptPage';

describe('ReceiptPage', () => {
  it('prints the receipt with the patient, modes and change', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['patient.view'] }) },
      'GET /api/v1/receipts/RCT-2026-000001': {
        status: 200,
        body: {
          receipt: {
            receiptNo: 'RCT-2026-000001',
            kind: 'PAYMENT',
            source: 'REG',
            total: 100,
            parts: [
              {
                partNo: 1,
                mode: 'CASH',
                amount: 100,
                tendered: 200,
                changeGiven: 100,
                reference: null,
              },
            ],
            paidAt: '2026-12-13T09:10:00',
          },
          collectedBy: 'Kavya Ramesh',
          patient: { id: 1, uhid: 'NH-UH-026101', fullName: 'Murugan Selvam' },
          purpose: 'Registration fee (first registration)',
        },
      },
    });
    renderRoutes(
      [{ path: '/receipts/:receiptNo', element: <ReceiptPage /> }],
      '/receipts/RCT-2026-000001',
    );
    expect(await screen.findByText('NH-UH-026101')).toBeInTheDocument();
    expect(screen.getAllByText('Murugan Selvam').length).toBeGreaterThan(0);
    expect(screen.getByText(/Rupees One Hundred Only/)).toBeInTheDocument();
    expect(screen.getByText('Cash given 200.00 · Change 100.00')).toBeInTheDocument();
    expect(screen.getByText(/Prepared By: Kavya Ramesh/)).toBeInTheDocument();
  });
});
