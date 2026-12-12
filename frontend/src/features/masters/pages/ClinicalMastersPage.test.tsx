import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { ClinicalMastersPage } from './ClinicalMastersPage';

const me = { status: 200, body: aUser({ permissions: ['clinical.masters'] }) };
const department = { id: 1, code: 'GM', name: 'General Medicine', active: true, version: 0 };
const doctor = {
  id: 7,
  userId: null,
  userName: null,
  departmentId: 1,
  departmentName: 'General Medicine',
  name: 'Dr. Kavitha Raman',
  qualification: 'MBBS, MD',
  registrationNo: 'TN-48213',
  room: 'OP-3',
  phone: null,
  feeNew: '350.00',
  feeRevisit: '200.00',
  ipVisitFee: '500.00',
  days: [1, 2, 3],
  start: '09:00',
  end: '13:00',
  active: true,
  version: 2,
};

const routes = [
  { path: '/clinical/masters', element: <ClinicalMastersPage tab="doctors" /> },
  { path: '/clinical/masters/tariff', element: <ClinicalMastersPage tab="tariff" /> },
  { path: '/clinical/masters/beds', element: <ClinicalMastersPage tab="beds" /> },
];

describe('ClinicalMastersPage', () => {
  it('lists doctors with their fees and saves a fee change with the version read', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/masters/doctors': { status: 200, body: [doctor] },
      'GET /api/v1/masters/departments': { status: 200, body: [department] },
      'GET /api/v1/masters/doctors/logins': { status: 200, body: [] },
      'PUT /api/v1/masters/doctors/7': { status: 200, body: { ...doctor, feeNew: '400.00' } },
    });
    renderRoutes(routes, '/clinical/masters');

    const row = (await screen.findByText('Dr. Kavitha Raman')).closest('tr');
    if (!row) throw new Error('no row');
    expect(within(row).getByText('Mon, Tue, Wed')).toBeInTheDocument();
    expect(within(row).getByText(/350\.00/)).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Edit Dr. Kavitha Raman' }));
    const fee = screen.getByLabelText('New visit fee');
    await userEvent.clear(fee);
    await userEvent.type(fee, '400');
    await userEvent.click(screen.getByRole('button', { name: /Save/ }));
    await waitFor(() => {
      expect(calls.find((c) => c.method === 'PUT')?.body).toMatchObject({
        feeNew: '400',
        feeRevisit: '200.00',
        days: [1, 2, 3],
        version: 2,
      });
    });
  });

  it('stops a doctor without OP days before calling the server', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/masters/doctors': { status: 200, body: [] },
      'GET /api/v1/masters/departments': { status: 200, body: [department] },
      'GET /api/v1/masters/doctors/logins': { status: 200, body: [] },
    });
    renderRoutes(routes, '/clinical/masters');
    await userEvent.click(await screen.findByRole('button', { name: /Add doctor/ }));
    await userEvent.type(screen.getByLabelText('Name'), 'Arun');
    for (const id of ['New visit fee', 'Revisit fee', 'IP visit fee']) {
      await userEvent.type(screen.getByLabelText(id), '300');
    }
    for (const day of ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat']) {
      await userEvent.click(screen.getByLabelText(day));
    }
    await userEvent.click(screen.getByRole('button', { name: /Save/ }));
    expect(await screen.findByText('Choose at least one OP day.')).toBeInTheDocument();
    expect(calls.some((c) => c.method === 'POST')).toBe(false);
  });

  it('shows the price history of a service, newest first', async () => {
    fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/masters/tariff': {
        status: 200,
        body: [
          {
            id: 3,
            code: 'XR-CHEST',
            name: 'X-Ray chest PA',
            category: 'INVESTIGATION',
            rate: '500.00',
            unit: 'EACH',
            opAllowed: true,
            ipAllowed: true,
            nonPayable: false,
            active: true,
            version: 1,
          },
        ],
      },
      'GET /api/v1/masters/tariff/3/history': {
        status: 200,
        body: [
          {
            version: 1,
            oldRate: '450.00',
            newRate: '500.00',
            reason: 'Film price rise',
            changedAt: '2026-12-12T09:00:00',
            changedBy: 'Owner',
          },
          {
            version: 0,
            oldRate: null,
            newRate: '450.00',
            reason: null,
            changedAt: '2026-12-01T09:00:00',
            changedBy: 'Owner',
          },
        ],
      },
    });
    renderRoutes(routes, '/clinical/masters/tariff');
    await userEvent.click(
      await screen.findByRole('button', { name: 'Price history of X-Ray chest PA' }),
    );
    expect(await screen.findByText('Film price rise')).toBeInTheDocument();
    expect(screen.getByText('First rate')).toBeInTheDocument();
  });

  it('shows the server refusal when a ward with beds is switched off', async () => {
    const ward = {
      id: 5,
      code: 'W1',
      name: 'Female general ward',
      category: 'GENERAL',
      floor: 'First floor',
      active: true,
      version: 0,
      beds: [{ id: 9, code: 'W1-1', active: true }],
    };
    fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/masters/bed-categories': {
        status: 200,
        body: [
          {
            code: 'GENERAL',
            label: 'General ward',
            bedRate: null,
            nursingRate: null,
            suggestedAdvance: null,
            activeBeds: 1,
          },
        ],
      },
      'GET /api/v1/masters/wards': { status: 200, body: [ward] },
      'PUT /api/v1/masters/wards/5': apiError(
        422,
        'WARD_IN_USE',
        'This ward still has beds in service. Switch the beds off first.',
      ),
    });
    renderRoutes(routes, '/clinical/masters/beds');
    expect(await screen.findByText('W1-1')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Edit Female general ward' }));
    await userEvent.click(screen.getByLabelText(/Active — its beds can be used/));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Save' }));
    expect(
      await screen.findByText('This ward still has beds in service. Switch the beds off first.'),
    ).toBeInTheDocument();
  });
});
