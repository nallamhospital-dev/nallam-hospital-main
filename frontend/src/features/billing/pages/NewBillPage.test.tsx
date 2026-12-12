import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aBill, profile } from '../fixtures';
import { NewBillPage } from './NewBillPage';

const routes = [
  { path: '/billing/new', element: <NewBillPage /> },
  { path: '/billing/print/:id', element: <p>Print page</p> },
  { path: '/billing/bills/:id', element: <p>Bill page</p> },
];
const me = { status: 200, body: aUser({ permissions: ['hbill.create', 'hbill.collect'] }) };
const patients = {
  status: 200,
  body: {
    rows: [
      {
        id: 1,
        uhid: 'NH-UH-000123',
        fullName: 'Sample Patient',
        gender: 'M',
        ageYears: 45,
        mobile: '9876543210',
        address: null,
        city: null,
        allergies: null,
        dob: '1981-01-01',
        registeredAt: '2026-12-01T10:00:00',
      },
    ],
    total: 1,
    page: 0,
    size: 25,
  },
};
const tariff = {
  status: 200,
  body: [{ id: 5, code: 'SRV-ECG', name: 'ECG', group: 'Investigations', rate: 300 }],
};

async function pickPatientAndService() {
  await userEvent.type(await screen.findByLabelText('Find patient'), 'Sam');
  await userEvent.click(await screen.findByRole('button', { name: /Sample Patient/ }));
  await userEvent.type(screen.getByLabelText('Find service'), 'ecg');
  await userEvent.click(await screen.findByRole('button', { name: /ECG/ }));
}

describe('NewBillPage', () => {
  it('bills a service, collects in cash and goes straight to the printout', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/print-profile': profile,
      'GET /api/v1/patients?page=0&q=Sam': patients,
      'GET /api/v1/bills/tariff?q=ecg': tariff,
      'POST /api/v1/bills': { status: 201, body: aBill({ id: 9 }) },
    });
    renderRoutes(routes, '/billing/new');
    await pickPatientAndService();
    await userEvent.click(screen.getByRole('button', { name: /Create bill, collect & print/ }));
    expect(await screen.findByText('Print page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/bills');
    expect(post?.body).toMatchObject({
      patientId: 1,
      requestedBy: 'PATIENT',
      lines: [{ tariffId: 5, qty: 1 }],
      payment: [{ mode: 'CASH', amount: '300.00' }],
    });
  });

  it('sends a discount above the limit for approval without taking money', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/print-profile': profile,
      'GET /api/v1/patients?page=0&q=Sam': patients,
      'GET /api/v1/bills/tariff?q=ecg': tariff,
      'POST /api/v1/bills': { status: 201, body: aBill({ id: 9, status: 'DISCOUNT_PENDING' }) },
    });
    renderRoutes(routes, '/billing/new');
    await pickPatientAndService();
    await userEvent.clear(screen.getByLabelText('Discount %'));
    await userEvent.type(screen.getByLabelText('Discount %'), '20');
    await userEvent.type(screen.getByLabelText('Discount reason'), 'Staff family');
    expect(screen.getByText(/the discount goes for approval/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /^Create bill$/ }));
    expect(await screen.findByText('Bill page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/bills');
    expect(post?.body).toMatchObject({ discount: '60.00', discountReason: 'Staff family' });
    expect(post?.body).not.toHaveProperty('payment');
  });
});
