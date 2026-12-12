import { act, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { RequireAuth } from './RequireAuth';

function renderSignedIn() {
  return renderRoutes(
    [
      { path: '/login', element: <p>Sign-in page</p> },
      { element: <RequireAuth />, children: [{ path: '/home', element: <p>Home page</p> }] },
    ],
    '/home',
  );
}

describe('IdleWatch', () => {
  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  it('warns a minute before the idle limit and lets the user stay', async () => {
    fakeServer({ 'GET /api/v1/auth/me': { status: 200, body: aUser({ idleMinutes: 30 }) } });
    renderSignedIn();
    await screen.findByText('Home page');

    await act(() => vi.advanceTimersByTimeAsync(29 * 60_000 + 5_000));
    expect(screen.getByRole('dialog', { name: 'Are you still there?' })).toBeInTheDocument();

    const user = userEvent.setup({ advanceTimers: (ms) => vi.advanceTimersByTime(ms) });
    await user.click(screen.getByRole('button', { name: 'Stay signed in' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByText('Home page')).toBeInTheDocument();
  });

  it('signs out at the idle limit and says why', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ idleMinutes: 30 }) },
      'POST /api/v1/auth/logout': { status: 204 },
    });
    const { router } = renderSignedIn();
    await screen.findByText('Home page');

    await act(() => vi.advanceTimersByTimeAsync(30 * 60_000 + 5_000));

    expect(await screen.findByText('Sign-in page')).toBeInTheDocument();
    expect(calls.some((c) => c.method === 'POST' && c.path === '/api/v1/auth/logout')).toBe(true);
    expect(router.state.location.state).toEqual({
      reason: 'You were signed out after a period of inactivity. Please sign in again.',
    });
  });
});
