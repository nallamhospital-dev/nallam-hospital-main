import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { renderRoutes } from '@/test/renderApp';
import { WorkstationsPage } from './WorkstationsPage';

const URL = '/api/v1/workstations';
const overview = {
  enforce: false,
  enforceVersion: 2,
  thisComputerRegistered: false,
  list: [],
  roles: [
    { id: 4, name: 'Laboratory' },
    { id: 6, name: 'Pharmacy Staff' },
  ],
};

describe('WorkstationsPage', () => {
  it('registers this computer for the ticked roles and turns the lock on with its version', async () => {
    const calls = fakeServer({
      [`GET ${URL}`]: { status: 200, body: overview },
      [`POST ${URL}`]: {
        status: 201,
        body: {
          id: 1,
          code: 'WS-01',
          name: 'Lab counter',
          location: null,
          active: true,
          roleIds: [4],
          roleNames: ['Laboratory'],
          addedAt: '2026-12-12T09:00:00',
          thisComputer: true,
        },
      },
      [`PUT ${URL}/enforce`]: {
        status: 200,
        body: { ...overview, enforce: true, enforceVersion: 3 },
      },
    });
    renderRoutes(
      [{ path: '/settings/workstations', element: <WorkstationsPage /> }],
      '/settings/workstations',
    );

    const button = await screen.findByRole('button', { name: /Register this computer/ });
    expect(button).toBeDisabled();
    await userEvent.type(screen.getByLabelText('Name'), 'Lab counter');
    await userEvent.click(screen.getByLabelText('Laboratory'));
    await userEvent.click(button);
    expect(await screen.findByText('This computer is now WS-01.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toEqual({
      name: 'Lab counter',
      location: '',
      roleIds: [4],
    });

    await userEvent.click(screen.getByRole('switch'));
    await waitFor(() => {
      expect(calls.find((c) => c.method === 'PUT')?.body).toEqual({ enforce: true, version: 2 });
    });
  });
});
