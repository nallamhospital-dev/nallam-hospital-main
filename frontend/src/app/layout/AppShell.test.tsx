import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { RequireAuth } from '@/app/auth/RequireAuth';
import { NotFoundPage } from '@/app/pages/NotFoundPage';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import type { RouteMeta } from './routeMeta';

const ME = 'GET /api/v1/auth/me';

function renderShell(path = '/home') {
  return renderRoutes(
    [
      { path: '/login', element: <p>Sign-in page</p> },
      {
        element: <RequireAuth />,
        children: [
          {
            path: '/home',
            element: <p>Home content</p>,
            handle: { title: 'Home' } satisfies RouteMeta,
          },
          { path: '*', element: <NotFoundPage />, handle: { title: 'Page not found' } },
        ],
      },
    ],
    path,
  );
}

afterEach(() => {
  delete document.documentElement.dataset['theme'];
});

describe('AppShell', () => {
  it('labels a staging server in the top bar and the tab title', async () => {
    fakeServer({ [ME]: { status: 200, body: aUser({ environment: 'STAGING' }) } });
    renderShell();

    expect(await screen.findByText('Staging')).toBeInTheDocument();
    expect(document.title).toMatch(/^\[Staging\] Home · /);
  });

  it('shows no environment label in production', async () => {
    fakeServer({ [ME]: { status: 200, body: aUser() } });
    renderShell();

    expect(await screen.findByText('Home content')).toBeInTheDocument();
    expect(screen.queryByText('Staging')).not.toBeInTheDocument();
    expect(document.title).not.toContain('[Staging]');
  });

  it.each([
    ['production', aUser({ permissions: ['grn.create'] })],
    ['staging without the store right', aUser({ environment: 'STAGING' })],
  ])('has no clear-stock button in %s', async (_where, user) => {
    fakeServer({ [ME]: { status: 200, body: user } });
    renderShell();

    expect(await screen.findByText('Home content')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Clear test stock' })).not.toBeInTheDocument();
  });

  it('clears test stock on staging only after the second yes', async () => {
    const calls = fakeServer({
      [ME]: {
        status: 200,
        body: aUser({ environment: 'STAGING', permissions: ['grn.create'] }),
      },
      'GET /api/v1/store/test-data': {
        status: 200,
        body: {
          items: 6,
          batches: 1,
          receipts: 2,
          kept: [{ name: 'Dolo 650', reason: 'sold in the pharmacy' }],
        },
      },
      'POST /api/v1/store/test-data/clear': {
        status: 200,
        body: { items: 6, batches: 1, receipts: 2, kept: [] },
      },
    });
    const posted = () => calls.filter((c) => c.path.endsWith('/test-data/clear'));
    renderShell();

    await userEvent.click(await screen.findByRole('button', { name: 'Clear test stock' }));
    expect(await screen.findByText(/sold in the pharmacy/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Clear stock and medicines' }));
    expect(posted()).toHaveLength(0);
    await userEvent.click(screen.getByRole('button', { name: 'Delete' }));

    expect(await screen.findByText('Test stock cleared')).toBeInTheDocument();
    expect(posted().map((c) => c.body)).toEqual([{ itemsToo: true }]);
  });

  it('shows only the menus the user holds a responsibility for', async () => {
    fakeServer({ [ME]: { status: 200, body: aUser({ permissions: ['patient.view'] }) } });
    renderShell();

    const nav = await screen.findByRole('complementary', { name: 'Main navigation' });
    expect(within(nav).getByRole('link', { name: 'Home' })).toHaveClass('active');
    expect(within(nav).queryByRole('link', { name: 'Settings' })).not.toBeInTheDocument();
    expect(screen.getByText('Home content')).toBeInTheDocument();
    expect(document.title).toBe('Home · Nallam Hospital');
  });

  it('shows Settings to a user who may manage settings', async () => {
    fakeServer({ [ME]: { status: 200, body: aUser({ permissions: ['settings.manage'] }) } });
    renderShell();

    const nav = await screen.findByRole('complementary', { name: 'Main navigation' });
    expect(within(nav).getByRole('link', { name: 'Settings' })).toHaveAttribute(
      'href',
      '/settings',
    );
  });

  it('applies the saved theme and saves a switch to dark on the account', async () => {
    const calls = fakeServer({
      [ME]: { status: 200, body: aUser() },
      'PUT /api/v1/me/preferences': {
        status: 200,
        body: aUser({ preferences: { theme: 'DARK', sidebarCollapsed: false } }),
      },
    });
    renderShell();

    await screen.findByText('Home content');
    expect(document.documentElement.dataset['theme']).toBe('light');
    await userEvent.click(screen.getByRole('button', { name: 'Switch light / dark theme' }));

    expect(document.documentElement.dataset['theme']).toBe('dark');
    expect(calls.find((c) => c.method === 'PUT')?.body).toEqual({
      theme: 'DARK',
      sidebarCollapsed: false,
    });
  });

  it('switches the theme back when the server refuses to save it', async () => {
    fakeServer({
      [ME]: { status: 200, body: aUser() },
      'PUT /api/v1/me/preferences': { status: 500 },
    });
    renderShell();

    await screen.findByText('Home content');
    await userEvent.click(screen.getByRole('button', { name: 'Switch light / dark theme' }));

    expect(await screen.findByText(/could not be saved/)).toBeInTheDocument();
    expect(document.documentElement.dataset['theme']).toBe('light');
  });

  it('collapses the sidebar and remembers it on the account', async () => {
    const calls = fakeServer({
      [ME]: { status: 200, body: aUser() },
      'PUT /api/v1/me/preferences': { status: 200, body: aUser() },
    });
    renderShell();

    await userEvent.click(await screen.findByRole('button', { name: 'Collapse sidebar' }));

    expect(document.body).toHaveClass('sb-collapsed');
    expect(calls.find((c) => c.method === 'PUT')?.body).toEqual({
      theme: 'LIGHT',
      sidebarCollapsed: true,
    });
  });

  it('asks before signing out, then returns to the sign-in page', async () => {
    const calls = fakeServer({
      [ME]: { status: 200, body: aUser() },
      'POST /api/v1/auth/logout': { status: 204 },
    });
    renderShell();

    await userEvent.click(await screen.findByRole('button', { name: /Priya Raman/ }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Sign out' }));
    expect(screen.getByRole('dialog', { name: 'Sign out?' })).toBeInTheDocument();
    expect(calls.some((c) => c.method === 'POST')).toBe(false);

    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }));
    expect(await screen.findByText('Sign-in page')).toBeInTheDocument();
    expect(calls.some((c) => c.path === '/api/v1/auth/logout')).toBe(true);
  });

  it('finds a page from the top-bar search and opens it with Enter', async () => {
    fakeServer({ [ME]: { status: 200, body: aUser({ permissions: ['settings.manage'] }) } });
    const { router } = renderShell();

    const search = await screen.findByRole('searchbox', { name: 'Global search' });
    await userEvent.type(search, 'sett{Enter}');

    expect(router.state.location.pathname).toBe('/settings');
  });

  it('finds a patient by mobile digits and opens the profile', async () => {
    fakeServer({
      [ME]: { status: 200, body: aUser({ permissions: ['patient.view'] }) },
      'GET /api/v1/patients?page=0&q=43210': {
        status: 200,
        body: {
          rows: [
            {
              id: 7,
              uhid: 'NH-UH-026007',
              fullName: 'Lakshmi Narayanan',
              gender: 'F',
              ageYears: 34,
              ageText: '34y',
              mobile: '9876543210',
              address: null,
              city: 'Hosur',
              allergies: null,
              dob: '1992-01-01',
              registeredAt: '2026-12-12T09:30:00',
            },
          ],
          total: 1,
          page: 0,
          size: 20,
        },
      },
    });
    const { router } = renderShell();

    await userEvent.type(await screen.findByRole('searchbox', { name: 'Global search' }), '43210');
    await userEvent.click(await screen.findByText('Lakshmi Narayanan'));
    expect(router.state.location.pathname).toBe('/patients/7');
  });

  it('shows "Page not found" inside the app for an unknown address', async () => {
    fakeServer({ [ME]: { status: 200, body: aUser() } });
    renderShell('/no-such-page');

    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to Home' })).toHaveAttribute('href', '/home');
  });

  it('shows no menus to a user who must first change the password', async () => {
    fakeServer({
      [ME]: { status: 200, body: aUser({ stage: 'MUST_CHANGE_PASSWORD', permissions: [] }) },
    });
    renderRoutes(
      [
        {
          element: <RequireAuth />,
          children: [{ path: '/profile/password', element: <p>Password step</p> }],
        },
      ],
      '/profile/password',
    );

    expect(await screen.findByText('Password step')).toBeInTheDocument();
    expect(screen.queryByRole('complementary')).not.toBeInTheDocument();
  });
});
