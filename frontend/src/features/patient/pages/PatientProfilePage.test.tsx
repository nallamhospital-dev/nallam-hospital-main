import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aPatient } from '../fixtures';
import { PatientProfilePage } from './PatientProfilePage';

const routes = [{ path: '/patients/:id', element: <PatientProfilePage /> }];

describe('PatientProfilePage', () => {
  it('shows the patient, prints a barcode card and edits with the record version', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['patient.view', 'patient.edit'] }),
      },
      'GET /api/v1/patients/7': { status: 200, body: aPatient() },
      'POST /api/v1/patients/duplicate-check': { status: 200, body: [] },
      'PUT /api/v1/patients/7': {
        status: 200,
        body: aPatient({ version: 1, city: 'Krishnagiri' }),
      },
    });
    renderRoutes(routes, '/patients/7?new=1');

    expect(await screen.findByRole('heading', { name: 'Lakshmi Narayanan' })).toBeInTheDocument();
    expect(screen.getByText(/Patient registered\./)).toBeInTheDocument();
    expect(screen.getByText('Allergy: Penicillin', { exact: false })).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: /Patient card/ }));
    const card = await screen.findByRole('dialog');
    expect(within(card).getByRole('img', { name: 'Barcode NH-UH-026007' })).toBeInTheDocument();
    const [closeCard] = within(card).getAllByRole('button', { name: 'Close' });
    if (closeCard) await userEvent.click(closeCard);

    await userEvent.click(screen.getByRole('button', { name: /Edit/ }));
    const city = await screen.findByLabelText('City');
    await userEvent.clear(city);
    await userEvent.type(city, 'Krishnagiri');
    await userEvent.click(screen.getByRole('button', { name: /Save changes/ }));
    expect(await screen.findByText('Patient details updated.')).toBeInTheDocument();
    const put = calls.find((c) => c.method === 'PUT');
    expect(put?.body).toMatchObject({ version: 0, patient: { city: 'Krishnagiri', age: 34 } });
  });

  it('hides edit without the permission and says when the patient does not exist', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['patient.view'] }) },
      'GET /api/v1/patients/7': { status: 200, body: aPatient() },
      'GET /api/v1/patients/8': apiError(404, 'NOT_FOUND', 'Not found'),
    });
    const { router } = renderRoutes(routes, '/patients/7');
    expect(await screen.findByRole('heading', { name: 'Lakshmi Narayanan' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Edit/ })).not.toBeInTheDocument();
    await router.navigate('/patients/8');
    expect(await screen.findByText('Patient not found')).toBeInTheDocument();
  });
});
