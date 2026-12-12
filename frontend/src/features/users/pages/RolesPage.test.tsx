import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { aUser } from '@/test/fixtures';
import { apiError, fakeServer } from '@/test/fakeServer';
import { renderRoutes } from '@/test/renderApp';
import type { ResponsibilityGroup, Role } from '../api';
import { RolesPage } from './RolesPage';

const owner = aUser({
  id: 1,
  role: { code: 'SUPER_ADMIN', name: 'Super Admin' },
  permissions: ['users.manage', 'roles.manage'],
});

const CATALOGUE: ResponsibilityGroup[] = [
  {
    name: 'Patients',
    responsibilities: [
      { code: 'patient.register', description: 'Register a patient' },
      { code: 'patient.view', description: 'Search and open patients' },
    ],
  },
  {
    name: 'Platform',
    responsibilities: [
      { code: 'audit.view', description: 'Read the audit log' },
      { code: 'settings.manage', description: 'Hospital settings' },
    ],
  },
];

const ROLES: Role[] = [
  {
    id: 1,
    code: 'SUPER_ADMIN',
    name: 'Super Admin',
    description: 'Everything',
    active: true,
    locked: true,
    needsTwoStep: true,
    responsibilities: ['audit.view', 'patient.view', 'settings.manage'],
    activeUsers: 1,
    version: 0,
  },
  {
    id: 3,
    code: 'RECEPTION',
    name: 'Reception',
    description: 'Front office',
    active: true,
    locked: false,
    needsTwoStep: false,
    responsibilities: ['patient.view'],
    activeUsers: 2,
    version: 4,
  },
];

function serve(extra: Record<string, Parameters<typeof fakeServer>[0][string]> = {}) {
  return fakeServer({
    'GET /api/v1/auth/me': { status: 200, body: owner },
    'GET /api/v1/roles': { status: 200, body: ROLES },
    'GET /api/v1/responsibilities': { status: 200, body: CATALOGUE },
    ...extra,
  });
}

describe('RolesPage', () => {
  it('lists roles; the Super Admin role is fixed', async () => {
    serve();
    renderRoutes([{ path: '/users/roles', element: <RolesPage /> }], '/users/roles');
    const superRow = within((await screen.findByText('Super Admin')).closest('tr') as HTMLElement);
    expect(superRow.getByText('Fixed')).toBeInTheDocument();
    expect(superRow.queryByRole('button')).not.toBeInTheDocument();
    const reception = within(screen.getByText('Reception').closest('tr') as HTMLElement);
    expect(reception.getByRole('button', { name: 'Edit: Reception' })).toBeInTheDocument();
  });

  it('makes a role from ticked responsibilities, never offering the reserved ones', async () => {
    const calls = serve({
      'POST /api/v1/roles': [
        apiError(409, 'ROLE_NAME_TAKEN', 'A role with this name already exists.'),
        { status: 201, body: { ...ROLES[1], id: 20, name: 'Night Desk' } },
      ],
    });
    renderRoutes([{ path: '/users/roles', element: <RolesPage /> }], '/users/roles');
    await userEvent.click(await screen.findByRole('button', { name: 'Add role' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'Add role' }));

    expect(await dialog.findByText('Register a patient')).toBeInTheDocument();
    expect(dialog.queryByText('Hospital settings')).not.toBeInTheDocument();

    await userEvent.click(dialog.getByRole('button', { name: 'Create role' }));
    expect(await dialog.findByText('Enter a name for the role.')).toBeInTheDocument();
    expect(dialog.getByText('Tick at least one responsibility.')).toBeInTheDocument();

    await userEvent.type(dialog.getByLabelText(/Role name/), 'Night Desk');
    const patients = within(dialog.getByRole('region', { name: 'Patients' }));
    await userEvent.click(patients.getByRole('button', { name: 'Select all' }));
    expect(patients.getByText('2 of 2')).toBeInTheDocument();
    await userEvent.type(dialog.getByLabelText('Search responsibilities'), 'audit');
    expect(dialog.queryByRole('region', { name: 'Patients' })).not.toBeInTheDocument();
    await userEvent.click(dialog.getByRole('checkbox', { name: /Read the audit log/ }));
    expect(dialog.getByText('3 responsibilities ticked')).toBeInTheDocument();
    await userEvent.click(dialog.getByRole('switch', { name: /Needs two-step/ }));

    await userEvent.click(dialog.getByRole('button', { name: 'Create role' }));
    expect(await dialog.findByText('A role with this name already exists.')).toBeInTheDocument();
    await userEvent.click(dialog.getByRole('button', { name: 'Create role' }));
    expect(await screen.findByText('Role Night Desk created.')).toBeInTheDocument();

    expect(calls.filter((c) => c.method === 'POST')[1]?.body).toEqual({
      name: 'Night Desk',
      description: '',
      needsTwoStep: true,
      responsibilities: ['audit.view', 'patient.register', 'patient.view'],
    });
  });

  it('edits with the version it read, so a parallel change is caught', async () => {
    const calls = serve({
      'PUT /api/v1/roles/3': apiError(
        409,
        'STALE_VERSION',
        'Someone else changed this. Reload and try again.',
      ),
    });
    renderRoutes([{ path: '/users/roles', element: <RolesPage /> }], '/users/roles');
    await userEvent.click(await screen.findByRole('button', { name: 'Edit: Reception' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'Edit role — Reception' }));
    await dialog.findByText('Register a patient');
    await userEvent.click(dialog.getByRole('button', { name: 'Save changes' }));
    expect(await dialog.findByText(/Someone else changed this/)).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'PUT')?.body).toMatchObject({ version: 4 });
  });
});
