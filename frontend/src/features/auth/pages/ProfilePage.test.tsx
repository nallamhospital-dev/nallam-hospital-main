import { screen } from '@testing-library/react';
import { aUser } from '@/test/fixtures';
import { fakeServer } from '@/test/fakeServer';
import { renderRoutes } from '@/test/renderApp';
import { ProfilePage } from './ProfilePage';

function renderAs(me: ReturnType<typeof aUser>) {
  fakeServer({ 'GET /api/v1/auth/me': { status: 200, body: me } });
  renderRoutes([{ path: '/profile', element: <ProfilePage /> }], '/profile');
}

describe('ProfilePage', () => {
  it('shows the last sign-in so a stranger’s use can be noticed', async () => {
    renderAs(aUser({ previousSignIn: { at: '2026-12-09T18:30:00+05:30', ip: '10.0.0.21' } }));
    expect(await screen.findByText(/10\.0\.0\.21/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Change password' })).toHaveAttribute(
      'href',
      '/profile/password',
    );
    expect(screen.getByRole('link', { name: 'Set up two-step sign-in' })).toBeInTheDocument();
    expect(screen.getByText('patient.view')).toBeInTheDocument();
  });

  it('says when two-step is already on, and hides it where it is not used', async () => {
    renderAs(aUser({ twoStepEnabled: true }));
    expect(await screen.findByText('Two-step sign-in is on')).toBeInTheDocument();
    expect(screen.getByText('This is your first sign-in')).toBeInTheDocument();
  });

  it('offers no two-step on staging', async () => {
    renderAs(aUser({ twoStepAvailable: false }));
    await screen.findByText('Change password');
    expect(screen.queryByText(/two-step/i)).not.toBeInTheDocument();
  });
});
