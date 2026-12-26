import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aPatient, aRow } from '../fixtures';

const registered = {
  patientId: 1,
  uhid: 'NH-UH-026101',
  feeStatus: 'NOT_APPLICABLE',
  receiptNo: null,
};
const noFee = { status: 200, body: { amount: null, canCollect: false } };
import { RegisterPatientPage } from './RegisterPatientPage';

const routes = [
  { path: '/patients/new', element: <RegisterPatientPage /> },
  { path: '/patients/:id', element: <p>Profile page</p> },
];

async function fillIn() {
  await userEvent.type(screen.getByLabelText(/Full name/), 'Lakshmi Narayanan');
  await userEvent.click(screen.getByRole('radio', { name: 'Female' }));
  await userEvent.type(screen.getByLabelText(/or Age/), '34');
  await userEvent.type(screen.getByLabelText(/Mobile number/), '9876543210');
}

describe('RegisterPatientPage', () => {
  it('checks the form before anything is sent', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['patient.register'] }) },
      'POST /api/v1/patients/duplicate-check': { status: 200, body: [] },
      'GET /api/v1/registration-fee': noFee,
    });
    renderRoutes(routes, '/patients/new');
    await userEvent.type(await screen.findByLabelText(/Mobile number/), '5123456789');
    await userEvent.click(screen.getByRole('button', { name: /Register patient/ }));
    expect(await screen.findByText('Enter a valid 10-digit mobile number.')).toBeInTheDocument();
    expect(screen.getByText('Select gender.')).toBeInTheDocument();
    expect(screen.getByText('Enter date of birth or age.')).toBeInTheDocument();
    expect(calls.some((c) => c.method === 'POST' && c.path === '/api/v1/registrations')).toBe(
      false,
    );
  });

  it('shows matches while typing and registers a different person only after a confirmation', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['patient.register'] }) },
      'POST /api/v1/patients/duplicate-check': {
        status: 200,
        body: [
          {
            patient: aRow(aPatient({ fullName: 'Meena Kumari', uhid: 'NH-UH-026001' })),
            strong: false,
          },
        ],
      },
      'GET /api/v1/registration-fee': noFee,
      'POST /api/v1/registrations': [
        apiError(409, 'POSSIBLE_DUPLICATE', 'This patient may already be registered.'),
        { status: 201, body: registered },
      ],
    });
    renderRoutes(routes, '/patients/new');
    await fillIn();
    expect(await screen.findByText('Meena Kumari')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: /Register patient/ }));
    await userEvent.click(await screen.findByRole('button', { name: 'Register as new' }));
    expect(await screen.findByText('Profile page')).toBeInTheDocument();

    const posts = calls.filter((c) => c.method === 'POST' && c.path === '/api/v1/registrations');
    expect(posts.map((c) => (c.body as { differentPerson: boolean }).differentPerson)).toEqual([
      false,
      true,
    ]);
    expect((posts[0]?.body as { patient: unknown }).patient).toMatchObject({
      fullName: 'Lakshmi Narayanan',
      gender: 'F',
      age: 34,
      dob: null,
      mobile: '9876543210',
      city: 'Denkanikottai',
      pincode: '635107',
    });
    await waitFor(() => {
      expect(calls.some((c) => c.path === '/api/v1/patients/duplicate-check')).toBe(true);
    });
  });

  it('takes the fee with the registration when a cash role registers', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['patient.register', 'hospital.closing'] }),
      },
      'POST /api/v1/patients/duplicate-check': { status: 200, body: [] },
      'GET /api/v1/registration-fee': { status: 200, body: { amount: 100, canCollect: true } },
      'POST /api/v1/registrations': {
        status: 201,
        body: { ...registered, feeStatus: 'PAID', receiptNo: 'RCT-2026-000001' },
      },
    });
    renderRoutes(routes, '/patients/new');
    expect(await screen.findByText(/Registration fee · ₹100/)).toBeInTheDocument();
    await fillIn();
    await userEvent.click(screen.getByRole('button', { name: /Register patient/ }));
    expect(await screen.findByText('Enter the cash given by the patient.')).toBeInTheDocument();
    expect(calls.some((c) => c.path === '/api/v1/registrations')).toBe(false);
    await userEvent.type(screen.getByLabelText(/Cash given by patient/), '200');
    expect(screen.queryByText('Enter the cash given by the patient.')).not.toBeInTheDocument();
    expect(screen.getByText('₹100.00', { selector: 'strong' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Register patient/ }));
    expect(await screen.findByText('Profile page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/registrations');
    expect((post?.body as { payment: unknown }).payment).toEqual([
      { mode: 'CASH', amount: '100.00', tendered: '200' },
    ]);
  });

  it('registers with the fee left due when the fee is not taken now', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['patient.register', 'hospital.closing'] }),
      },
      'POST /api/v1/patients/duplicate-check': { status: 200, body: [] },
      'GET /api/v1/registration-fee': { status: 200, body: { amount: 100, canCollect: true } },
      'POST /api/v1/registrations': { status: 201, body: { ...registered, feeStatus: 'DUE' } },
    });
    renderRoutes(routes, '/patients/new');
    await userEvent.click(await screen.findByLabelText(/Collect the fee now/));
    await fillIn();
    await userEvent.click(screen.getByRole('button', { name: /Register patient/ }));
    expect(await screen.findByText('Profile page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/registrations');
    expect(post?.body).not.toHaveProperty('payment');
  });
});
