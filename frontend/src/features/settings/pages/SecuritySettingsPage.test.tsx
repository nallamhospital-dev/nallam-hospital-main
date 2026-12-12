import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { renderRoutes } from '@/test/renderApp';
import { SecuritySettingsPage } from './SecuritySettingsPage';

const SWITCH = '/api/v1/settings/security/two-step';

function renderPage() {
  renderRoutes(
    [{ path: '/settings/security', element: <SecuritySettingsPage /> }],
    '/settings/security',
  );
}

describe('SecuritySettingsPage', () => {
  it('turns two-step off only after the Super Admin types the password', async () => {
    const calls = fakeServer({
      [`GET ${SWITCH}`]: { status: 200, body: { available: true, on: true } },
      [`PUT ${SWITCH}`]: [
        apiError(422, 'PASSWORD_CURRENT_WRONG', 'Your current password is not right.'),
        { status: 200, body: { available: true, on: false } },
      ],
    });
    renderPage();

    const toggle = await screen.findByRole('switch', { name: /phone code/ });
    expect(toggle).toBeChecked();
    await userEvent.click(toggle);

    const dialog = await screen.findByRole('dialog', { name: 'Turn off two-step sign-in?' });
    expect(dialog).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Turn off' }));
    expect(await screen.findByText('Enter your password.')).toBeInTheDocument();
    expect(calls.some((c) => c.method === 'PUT')).toBe(false);

    await userEvent.type(screen.getByLabelText('Your password, to confirm'), 'wrong-one');
    await userEvent.click(screen.getByRole('button', { name: 'Turn off' }));
    expect(await screen.findByText('Your current password is not right.')).toBeInTheDocument();

    await userEvent.type(screen.getByLabelText('Your password, to confirm'), 'right-one');
    await userEvent.click(screen.getByRole('button', { name: 'Turn off' }));

    expect(await screen.findByText(/off from the next sign-in/)).toBeInTheDocument();
    expect(screen.getByRole('switch', { name: /phone code/ })).not.toBeChecked();
    expect(screen.getByText(/Owner and Admin sign in with the password only/)).toBeInTheDocument();
    expect(calls.filter((c) => c.method === 'PUT').map((c) => c.body)).toEqual([
      { on: false, currentPassword: 'wrong-one' },
      { on: false, currentPassword: 'right-one' },
    ]);
  });

  it('cancelling leaves the switch as it was', async () => {
    fakeServer({ [`GET ${SWITCH}`]: { status: 200, body: { available: true, on: true } } });
    renderPage();

    await userEvent.click(await screen.findByRole('switch', { name: /phone code/ }));
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('switch', { name: /phone code/ })).toBeChecked();
  });

  it('says two-step is not used on staging', async () => {
    fakeServer({ [`GET ${SWITCH}`]: { status: 200, body: { available: false, on: true } } });
    renderPage();

    expect(await screen.findByText(/not used on this system/)).toBeInTheDocument();
    expect(screen.queryByRole('switch')).not.toBeInTheDocument();
  });
  it('shows the sign-in rules read-only, with a warning when relaxed', async () => {
    fakeServer({
      [`GET ${SWITCH}`]: { status: 200, body: { available: false, on: false } },
      'GET /api/v1/settings/security/sign-in-rules': {
        status: 200,
        body: {
          idleMinutes: 30,
          absoluteHours: 12,
          singleSession: true,
          lockoutAttempts: 5,
          lockoutBaseMinutes: 15,
          lockoutMaxHours: 24,
          passwordMinLength: 6,
          passwordHistory: 5,
          productionStrength: false,
        },
      },
    });
    renderPage();
    expect(await screen.findByText('5 wrong passwords')).toBeInTheDocument();
    expect(screen.getByText('At least 6 characters')).toBeInTheDocument();
    expect(screen.getByText(/relaxed for testing/)).toBeInTheDocument();
    expect(screen.queryByRole('spinbutton')).not.toBeInTheDocument();
  });
});
