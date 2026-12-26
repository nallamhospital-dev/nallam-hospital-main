import { screen } from '@testing-library/react';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { ymd } from '../api';
import { ServiceReconciliationPage } from './ServiceReconciliationPage';

const from = ymd(new Date(Date.now() - 6 * 86_400_000));
const to = ymd(new Date());

describe('ServiceReconciliationPage', () => {
  it('shows requested, billed and done per department and lists what was never billed', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['management.view'] }) },
      [`GET /api/v1/orders/reconciliation?from=${from}&to=${to}`]: {
        status: 200,
        body: {
          from: '2026-12-10',
          to: '2026-12-16',
          rows: [
            {
              category: 'INVESTIGATION',
              requested: 5,
              notBilled: 1,
              billed: 4,
              cleared: 3,
              completed: 2,
              pending: 1,
              value: 1200,
            },
          ],
          unbilled: [
            {
              id: 9,
              kind: 'SERVICE',
              status: 'REQUESTED',
              tariffId: 7,
              code: 'ECG',
              name: 'ECG',
              category: 'INVESTIGATION',
              rate: 300,
              patientId: 1,
              patientUhid: 'NH-UH-000123',
              patientName: 'Meena R',
              patientGender: 'F',
              patientAge: '52y',
              doctor: 'Dr. Rao',
              orderNo: 'ORD-000009',
              orderedAt: '2026-12-16T09:00:00',
              orderedBy: 'Kavya',
              billId: null,
              billNo: null,
              access: 'Not billed',
              accessTone: 'danger',
              ready: false,
              completedAt: null,
              completedBy: null,
              notes: null,
            },
          ],
        },
      },
    });
    renderRoutes(
      [{ path: '/services/reconciliation', element: <ServiceReconciliationPage /> }],
      '/services/reconciliation',
    );
    expect(await screen.findByText('Investigations (ECG)')).toBeInTheDocument();
    expect(screen.getByText('₹1,200.00')).toBeInTheDocument();
    expect(screen.getByText('Advised but not billed')).toBeInTheDocument();
    expect(screen.getByText('ECG — Meena R')).toBeInTheDocument();
  });
});
