import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { aUser } from '@/test/fixtures';
import { apiError, fakeServer } from '@/test/fakeServer';
import { renderRoutes } from '@/test/renderApp';
import type { Role, UserAccount } from '../api';
import { UsersPage } from './UsersPage';

const ME = '/api/v1/auth/me';
const owner = aUser({
  id: 1,
  fullName: 'Hospital Owner',
  role: { code: 'SUPER_ADMIN', name: 'Super Admin' },
  permissions: ['users.manage', 'roles.manage', 'patient.view'],
});

const role = (over: Partial<Role>): Role => ({
  id: 1,
  code: 'SUPER_ADMIN',
  name: 'Super Admin',
  description: 'Everything',
  active: true,
  locked: true,
  needsTwoStep: true,
  responsibilities: ['users.manage', 'patient.view'],
  activeUsers: 1,
  version: 0,
  ...over,
});

const ROLES = [
  role({}),
  role({
    id: 3,
    code: 'RECEPTION',
    name: 'Reception',
    description: 'Front office',
    locked: false,
    needsTwoStep: false,
    responsibilities: ['patient.view'],
  }),
  role({
    id: 9,
    code: 'OLD',
    name: 'Old Role',
    locked: false,
    active: false,
    responsibilities: [],
  }),
];

const account = (over: Partial<UserAccount>): UserAccount => ({
  id: 1,
  username: 'owner',
  fullName: 'Hospital Owner',
  phone: null,
  designation: 'Owner',
  qualification: null,
  councilRegNo: null,
  signatory: false,
  hasSignature: false,
  roleId: 1,
  roleName: 'Super Admin',
  status: 'ACTIVE',
  locked: false,
  twoStepSetUp: true,
  mustChangePassword: false,
  lastSignInAt: '2026-12-10T09:00:00+05:30',
  version: 0,
  ...over,
});

const PRIYA = account({
  id: 7,
  username: 'reception1',
  fullName: 'Priya Raman',
  roleId: 3,
  roleName: 'Reception',
  locked: true,
  twoStepSetUp: false,
  lastSignInAt: null,
});

function serve(extra: Record<string, Parameters<typeof fakeServer>[0][string]> = {}) {
  return fakeServer({
    [`GET ${ME}`]: { status: 200, body: owner },
    'GET /api/v1/roles': { status: 200, body: ROLES },
    'GET /api/v1/users': {
      status: 200,
      body: { users: [account({}), PRIYA], maxAccounts: 10, activeAccounts: 2 },
    },
    ...extra,
  });
}

function renderPage() {
  renderRoutes([{ path: '/users', element: <UsersPage /> }], '/users');
}

describe('UsersPage', () => {
  it('shows the demo overview, the accounts and the access matrix', async () => {
    serve();
    renderPage();

    expect(await screen.findByText('Active Accounts')).toBeInTheDocument();
    expect(screen.getByText('/ 10')).toBeInTheDocument();
    const priya = screen.getByText('Priya Raman').closest('tr');
    expect(priya).not.toBeNull();
    const row = within(priya as HTMLElement);
    expect(row.getByText('reception1')).toBeInTheDocument();
    expect(row.getByText('Locked')).toBeInTheDocument();
    expect(row.getByText('Not signed in yet')).toBeInTheDocument();
    expect(row.getByRole('button', { name: 'Unlock: Priya Raman' })).toBeInTheDocument();
    expect(row.queryByRole('button', { name: /Reset two-step/ })).not.toBeInTheDocument();

    const mine = within(screen.getAllByText('Hospital Owner')[0]?.closest('tr') as HTMLElement);
    expect(mine.getByText('You')).toBeInTheDocument();
    expect(mine.queryByRole('button', { name: /Deactivate/ })).not.toBeInTheDocument();

    const matrix = screen.getByRole('region', { name: 'What each role can open' });
    expect(within(matrix).getByRole('columnheader', { name: 'Reception' })).toBeInTheDocument();
    expect(
      within(matrix).queryByRole('columnheader', { name: 'Old Role' }),
    ).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Roles & responsibilities/ })).toBeInTheDocument();
  });

  it('creates an account with a temporary password, checking the form first', async () => {
    const calls = serve({
      'POST /api/v1/users': [
        apiError(409, 'USERNAME_TAKEN', 'This username is already in use.'),
        { status: 201, body: account({ id: 12, username: 'lab1', fullName: 'Lakshmi Devi' }) },
      ],
    });
    renderPage();
    await userEvent.click(await screen.findByRole('button', { name: 'Add user' }));

    const dialog = await screen.findByRole('dialog', { name: 'Add user account' });
    expect(within(dialog).getByText('2 of 10 accounts in use')).toBeInTheDocument();
    const form = within(dialog);
    expect(form.queryByRole('radio', { name: /Old Role/ })).not.toBeInTheDocument();
    await userEvent.click(form.getByRole('button', { name: 'Create account' }));
    expect(await form.findByText('Enter the full name.')).toBeInTheDocument();

    await userEvent.type(form.getByLabelText(/Full name/), 'Lakshmi Devi');
    await userEvent.type(form.getByLabelText(/Username/), 'Lab 1');
    await userEvent.click(form.getByRole('radio', { name: /Reception/ }));
    await userEvent.click(form.getByRole('switch', { name: /Authorised signatory/ }));
    await userEvent.type(form.getByLabelText(/^Temporary password/), 'Godavari-Delta-27');
    await userEvent.type(form.getByLabelText(/^Confirm password/), 'Godavari-Delta-28');
    await userEvent.click(form.getByRole('button', { name: 'Create account' }));
    expect(await form.findAllByText('Needed for a lab signatory.')).toHaveLength(2);
    expect(form.getByText('The passwords do not match.')).toBeInTheDocument();

    await userEvent.click(form.getByRole('switch', { name: /Authorised signatory/ }));
    await userEvent.clear(form.getByLabelText(/^Confirm password/));
    await userEvent.type(form.getByLabelText(/^Confirm password/), 'Godavari-Delta-27');
    await userEvent.click(form.getByRole('button', { name: 'Create account' }));
    expect(await form.findByText('This username is already in use.')).toBeInTheDocument();

    await userEvent.click(form.getByRole('button', { name: 'Create account' }));
    expect(await screen.findByText('Account created for Lakshmi Devi.')).toBeInTheDocument();
    const posts = calls.filter((c) => c.method === 'POST').map((c) => c.body);
    expect(posts[1]).toEqual({
      username: 'lab1',
      fullName: 'Lakshmi Devi',
      phone: '',
      roleId: 3,
      designation: '',
      qualification: '',
      councilRegNo: '',
      signatory: false,
      temporaryPassword: 'Godavari-Delta-27',
    });
  });

  it('asks before deactivating and shows the server refusal', async () => {
    const calls = serve({
      'POST /api/v1/users/7/disable': apiError(
        422,
        'LAST_SUPER_ADMIN',
        'At least one active Super Admin account is required.',
      ),
    });
    renderPage();
    await userEvent.click(await screen.findByRole('button', { name: 'Deactivate: Priya Raman' }));
    const dialog = await screen.findByRole('dialog', { name: 'Deactivate Priya Raman?' });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Deactivate' }));
    expect(
      await within(dialog).findByText('At least one active Super Admin account is required.'),
    ).toBeInTheDocument();
    expect(calls.filter((c) => c.method === 'POST')).toHaveLength(1);
  });

  it('cannot add beyond the licence', async () => {
    fakeServer({
      [`GET ${ME}`]: { status: 200, body: owner },
      'GET /api/v1/roles': { status: 200, body: ROLES },
      'GET /api/v1/users': {
        status: 200,
        body: { users: [account({})], maxAccounts: 1, activeAccounts: 1 },
      },
    });
    renderPage();
    expect(await screen.findByRole('button', { name: 'Add user' })).toBeDisabled();
  });
});
