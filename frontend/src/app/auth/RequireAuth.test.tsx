import { act, screen } from '@testing-library/react';
import { clearSignOutReason, forgetUserOnRequest } from '@/shared/hooks/signOut';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { RequireAuth } from './RequireAuth';

function renderGuarded(path: string) {
  return renderRoutes(
    [
      { path: '/login', element: <p>Sign-in page</p> },
      {
        element: <RequireAuth />,
        children: [
          { path: '/home', element: <p>Home page</p> },
          { path: '/profile/password', element: <p>Password page</p> },
          { path: '/profile/two-step', element: <p>Two-step page</p> },
        ],
      },
    ],
    path,
  );
}

describe('RequireAuth', () => {
  it('sends a visitor without a session to sign-in, remembering the page', async () => {
    fakeServer({ 'GET /api/v1/auth/me': apiError(401, 'NOT_SIGNED_IN', 'Please sign in.') });
    const { router } = renderGuarded('/home');

    expect(await screen.findByText('Sign-in page')).toBeInTheDocument();
    expect(router.state.location.search).toBe('?next=%2Fhome');
  });

  it('shows the page to a fully signed-in user', async () => {
    fakeServer({ 'GET /api/v1/auth/me': { status: 200, body: aUser() } });
    renderGuarded('/home');

    expect(await screen.findByText('Home page')).toBeInTheDocument();
  });

  it.each([
    ['MUST_CHANGE_PASSWORD', 'Password page'],
    ['MUST_SET_UP_TWO_STEP', 'Two-step page'],
  ] as const)('keeps a %s session on its step', async (stage, page) => {
    fakeServer({ 'GET /api/v1/auth/me': { status: 200, body: aUser({ stage, permissions: [] }) } });
    renderGuarded('/home');

    expect(await screen.findByText(page)).toBeInTheDocument();
  });

  it('forgets the page after a sign-out the user asked for', async () => {
    fakeServer({ 'GET /api/v1/auth/me': { status: 200, body: aUser() } });
    const { router, client } = renderGuarded('/home');
    await screen.findByText('Home page');
    act(() => {
      forgetUserOnRequest(client);
    });
    expect(await screen.findByText('Sign-in page')).toBeInTheDocument();
    expect(router.state.location.search).toBe('');
    clearSignOutReason();
  });
});
