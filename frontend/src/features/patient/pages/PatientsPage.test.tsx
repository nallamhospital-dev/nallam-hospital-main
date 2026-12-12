import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aPatient, aRow } from '../fixtures';
import { PatientsPage } from './PatientsPage';

const summary = { status: 200, body: { total: 1, registeredToday: 1, withAllergies: 1 } };
const page = (rows: unknown[]) => ({
  status: 200,
  body: { rows, total: rows.length, page: 0, size: 25 },
});

describe('PatientsPage', () => {
  it('lists patients, searches on the server and offers registration to reception', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['patient.view', 'patient.register'] }),
      },
      'GET /api/v1/patients/summary': summary,
      'GET /api/v1/patients?page=0': page([aRow()]),
      'GET /api/v1/patients?page=0&q=meena': page([]),
    });
    renderRoutes([{ path: '/patients', element: <PatientsPage /> }], '/patients');

    expect(await screen.findByText('Lakshmi Narayanan')).toBeInTheDocument();
    expect(screen.getByText('Allergy: Penicillin')).toBeInTheDocument();
    expect(screen.getByText('+91 98765 43210')).toBeInTheDocument();
    expect(screen.getAllByRole('link', { name: /Register patient/ }).length).toBeGreaterThan(0);

    await userEvent.type(screen.getByLabelText('Search patients'), 'meena');
    expect(await screen.findByText('No patient found')).toBeInTheDocument();
    await waitFor(() => {
      expect(calls.some((c) => c.path === '/api/v1/patients?page=0&q=meena')).toBe(true);
    });
  });

  it('hides registration from roles that only view', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['patient.view'] }) },
      'GET /api/v1/patients/summary': summary,
      'GET /api/v1/patients?page=0': page([aRow(aPatient({ allergies: null }))]),
    });
    renderRoutes([{ path: '/patients', element: <PatientsPage /> }], '/patients');
    expect(await screen.findByText('Lakshmi Narayanan')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Register patient/ })).not.toBeInTheDocument();
  });
});
