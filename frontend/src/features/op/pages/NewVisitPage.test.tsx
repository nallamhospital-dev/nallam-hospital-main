import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { NewVisitPage } from './NewVisitPage';

const routes = [{ path: '/op/new', element: <NewVisitPage /> }];
const patients = {
  status: 200,
  body: {
    rows: [
      {
        id: 1,
        uhid: 'NH-UH-000123',
        fullName: 'Sample Patient',
        gender: 'F',
        ageYears: 34,
        ageText: '34y',
        mobile: '9876543210',
        address: null,
        city: null,
        allergies: null,
        dob: '1992-01-01',
        registeredAt: '2026-12-01T10:00:00',
      },
    ],
    total: 1,
    page: 0,
    size: 25,
  },
};
const doctors = {
  status: 200,
  body: [
    {
      id: 7,
      name: 'Dr Test',
      qualification: 'MD',
      departmentName: 'General Medicine',
      room: '12',
      newFee: 500,
      revisitFee: 250,
      availableToday: true,
      hoursToday: '09:00–13:00',
      waiting: 2,
    },
  ],
};
const visit = {
  id: 3,
  businessDate: '2026-12-14',
  token: 'GM-003',
  patientId: 1,
  uhid: 'NH-UH-000123',
  patientName: 'Sample Patient',
  gender: 'F',
  age: 34,
  mobile: '9876543210',
  allergies: null,
  doctorId: 7,
  doctorName: 'Dr Test',
  departmentName: 'General Medicine',
  room: '12',
  visitType: 'NEW',
  emergency: false,
  fee: 500,
  billId: 4,
  billNo: 'NH-OPD-A000004',
  feeStatus: 'PAID',
  status: 'WAITING',
  skips: 0,
  vitals: null,
  createdAt: '2026-12-14T10:00:00',
  calledAt: null,
  completedAt: null,
  cancelReason: null,
  admitReason: null,
};

async function pick() {
  await userEvent.type(await screen.findByLabelText('Find patient'), 'Sam');
  await userEvent.click(await screen.findByRole('button', { name: /Sample Patient/ }));
  await userEvent.click(await screen.findByRole('button', { name: /Dr Test/ }));
}

describe('NewVisitPage', () => {
  it('takes the fee the rules decide and issues a token', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['op.register'] }) },
      'GET /api/v1/op/doctors-today': doctors,
      'GET /api/v1/registration-fee': { status: 200, body: { amount: 100, canCollect: true } },
      'GET /api/v1/patients?page=0&q=Sam': patients,
      'GET /api/v1/op/fee-preview?patientId=1&doctorId=7&emergency=false': {
        status: 200,
        body: { visitType: 'NEW', fee: 500, registrationFeeStatus: 'PAID', note: null },
      },
      'POST /api/v1/op/visits': { status: 201, body: visit },
    });
    renderRoutes(routes, '/op/new');
    await pick();
    expect(await screen.findByText('₹500.00')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Collect fee & issue token/ }));
    expect(await screen.findByText('GM-003')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/op/visits');
    expect(post?.body).toMatchObject({
      patientId: 1,
      doctorId: 7,
      emergency: false,
      payment: [{ mode: 'CASH', amount: '500.00' }],
    });
  });

  it('asks for the registration fee first when it is due', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['op.register'] }) },
      'GET /api/v1/op/doctors-today': doctors,
      'GET /api/v1/registration-fee': { status: 200, body: { amount: 100, canCollect: true } },
      'GET /api/v1/patients?page=0&q=Sam': patients,
      'GET /api/v1/op/fee-preview?patientId=1&doctorId=7&emergency=false': {
        status: 200,
        body: { visitType: 'NEW', fee: 500, registrationFeeStatus: 'DUE', note: null },
      },
    });
    renderRoutes(routes, '/op/new');
    await pick();
    expect(
      await screen.findByRole('button', { name: /Collect registration fee/ }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /issue token/ })).not.toBeInTheDocument();
  });
});
