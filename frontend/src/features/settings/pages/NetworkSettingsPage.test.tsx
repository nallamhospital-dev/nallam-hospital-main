import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { NetworkSettingsPage } from './NetworkSettingsPage';

const URL = '/api/v1/allowed-networks';
const overview = {
  switches: {
    restrictStaff: true,
    restrictStaffVersion: 1,
    ownerAnywhere: true,
    ownerAnywhereVersion: 3,
  },
  networks: [
    {
      id: 5,
      label: 'Reception broadband',
      cidr: '49.204.118.0/24',
      active: true,
      addedAt: '2026-12-10T10:00:00',
    },
  ],
  yourAddress: '49.204.118.77',
};

function renderPage() {
  renderRoutes(
    [{ path: '/settings/network', element: <NetworkSettingsPage /> }],
    '/settings/network',
  );
}

describe('NetworkSettingsPage', () => {
  it('adds this computer’s connection', async () => {
    const calls = fakeServer({
      [`GET ${URL}`]: { status: 200, body: overview },
      [`POST ${URL}`]: { status: 201, body: overview.networks[0] },
    });
    renderPage();

    await userEvent.type(await screen.findByLabelText('Connection name'), 'Pharmacy router');
    await userEvent.click(screen.getByRole('button', { name: 'Use this address' }));
    await userEvent.click(screen.getByRole('button', { name: 'Add' }));

    expect(await screen.findByText('Connection added.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toEqual({
      label: 'Pharmacy router',
      address: '49.204.118.77',
    });
  });

  it('says the network lock is not applied on staging', async () => {
    fakeServer({
      [`GET ${URL}`]: { status: 200, body: overview },
      'GET /api/v1/auth/me': { status: 200, body: aUser({ environment: 'STAGING' }) },
    });
    renderPage();

    expect(await screen.findByText(/sign-in does not check the network here/)).toBeInTheDocument();
  });

  it('sends both switches with their versions', async () => {
    const calls = fakeServer({
      [`GET ${URL}`]: { status: 200, body: overview },
      [`PUT ${URL}/switches`]: { status: 200, body: overview.switches },
    });
    renderPage();
    await userEvent.click(await screen.findByRole('switch', { name: /Owner can sign in/ }));
    expect(await screen.findByText('Network access updated.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'PUT')?.body).toEqual({
      ...overview.switches,
      ownerAnywhere: false,
    });
  });

  it('asks before removing, and shows why the server refused', async () => {
    fakeServer({
      [`GET ${URL}`]: { status: 200, body: overview },
      [`DELETE ${URL}/5`]: apiError(
        422,
        'WOULD_LOCK_YOU_OUT',
        'You are not on an allowed network now, so this would stop you signing in.',
      ),
    });
    renderPage();
    await userEvent.click(
      await screen.findByRole('button', { name: 'Remove Reception broadband' }),
    );
    const dialog = await screen.findByRole('dialog');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Remove' }));
    expect(await within(dialog).findByText(/would stop you signing in/)).toBeInTheDocument();
  });
});
