import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aPatient, aRow } from '../fixtures';
import { RegisterPatientPage } from './RegisterPatientPage';

const routes = [
  { path: '/patients/new', element: <RegisterPatientPage /> },
  { path: '/patients/:id', element: <p>Profile page</p> },
];

async function fillIn() {
  await userEvent.type(screen.getByLabelText(/Full name/), 'Lakshmi Narayanan');
  await userEvent.click(screen.getByRole('radio', { name: 'Female' }));
  await userEvent.type(screen.getByLabelText('or Age'), '34');
  await userEvent.type(screen.getByLabelText(/Mobile number/), '9876543210');
}

describe('RegisterPatientPage', () => {
  it('checks the form before anything is sent', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['patient.register'] }) },
      'POST /api/v1/patients/duplicate-check': { status: 200, body: [] },
    });
    renderRoutes(routes, '/patients/new');
    await userEvent.type(await screen.findByLabelText(/Mobile number/), '5123456789');
    await userEvent.click(screen.getByRole('button', { name: /Register patient/ }));
    expect(await screen.findByText('Enter a valid 10-digit mobile number.')).toBeInTheDocument();
    expect(screen.getByText('Select gender.')).toBeInTheDocument();
    expect(screen.getByText('Enter date of birth or age.')).toBeInTheDocument();
    expect(calls.some((c) => c.method === 'POST' && c.path === '/api/v1/patients')).toBe(false);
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
      'POST /api/v1/patients': [
        apiError(409, 'POSSIBLE_DUPLICATE', 'This patient may already be registered.'),
        { status: 201, body: aPatient() },
      ],
    });
    renderRoutes(routes, '/patients/new');
    await fillIn();
    expect(await screen.findByText('Meena Kumari')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: /Register patient/ }));
    await userEvent.click(await screen.findByRole('button', { name: 'Register as new' }));
    expect(await screen.findByText('Profile page')).toBeInTheDocument();

    const posts = calls.filter((c) => c.method === 'POST' && c.path === '/api/v1/patients');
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
      city: 'Hosur',
    });
    await waitFor(() => {
      expect(calls.some((c) => c.path === '/api/v1/patients/duplicate-check')).toBe(true);
    });
  });
});
