import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { LoginPage } from './LoginPage';

const notSignedIn = apiError(401, 'NOT_SIGNED_IN', 'Please sign in.');

function renderLogin(path = '/login') {
  return renderRoutes(
    [
      { path: '/login', element: <LoginPage /> },
      { path: '/home', element: <p>Home page</p> },
      { path: '/pharmacy', element: <p>Pharmacy page</p> },
      { path: '/profile/password', element: <p>Password page</p> },
    ],
    path,
  );
}

describe('LoginPage', () => {
  beforeEach(() => {
    document.cookie = 'XSRF-TOKEN=csrf-1';
  });

  it('copies the prototype wording and has no "Keep me signed in"', async () => {
    fakeServer({ 'GET /api/v1/auth/me': notSignedIn, 'GET /api/v1/auth/csrf': { status: 204 } });
    renderLogin();

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.getByText('Use your hospital staff account to continue.')).toBeInTheDocument();
    expect(
      screen.getByText('Authorised hospital staff only. All activity is recorded.'),
    ).toBeInTheDocument();
    expect(screen.queryByText(/keep me signed in/i)).not.toBeInTheDocument();
  });

  it('asks for both fields when nothing is typed, without calling the server', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': notSignedIn,
      'GET /api/v1/auth/csrf': { status: 204 },
    });
    renderLogin();

    await userEvent.click(await screen.findByRole('button', { name: /sign in/i }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Enter your username and password.');
    expect(calls.some((c) => c.path === '/api/v1/auth/login')).toBe(false);
  });

  it('shows the server message and clears the password when sign-in is refused', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': notSignedIn,
      'GET /api/v1/auth/csrf': { status: 204 },
      'POST /api/v1/auth/login': apiError(401, 'BAD_CREDENTIALS', 'Wrong user name or password.'),
    });
    renderLogin();

    await userEvent.type(await screen.findByLabelText('Username'), 'reception1');
    await userEvent.type(screen.getByLabelText('Password'), 'not-the-password');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Wrong user name or password.');
    expect(screen.getByLabelText('Password')).toHaveValue('');
    const sent = calls.find((c) => c.path === '/api/v1/auth/login');
    expect(sent?.body).toEqual({ username: 'reception1', password: 'not-the-password' });
    expect(sent?.headers.get('X-XSRF-TOKEN')).toBe('csrf-1');
  });

  it('goes to the page asked for after signing in', async () => {
    fakeServer({
      'GET /api/v1/auth/me': notSignedIn,
      'GET /api/v1/auth/csrf': { status: 204 },
      'POST /api/v1/auth/login': { status: 200, body: { next: 'SIGNED_IN', me: aUser() } },
    });
    renderLogin('/login?next=%2Fpharmacy');

    await userEvent.type(await screen.findByLabelText('Username'), 'reception1');
    await userEvent.type(screen.getByLabelText('Password'), 'Kaveri-River-Monsoon-26');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText('Pharmacy page')).toBeInTheDocument();
  });

  it('never follows a link to another site', async () => {
    fakeServer({
      'GET /api/v1/auth/me': notSignedIn,
      'GET /api/v1/auth/csrf': { status: 204 },
      'POST /api/v1/auth/login': { status: 200, body: { next: 'SIGNED_IN', me: aUser() } },
    });
    renderLogin('/login?next=%2F%2Fevil.example');

    await userEvent.type(await screen.findByLabelText('Username'), 'reception1');
    await userEvent.type(screen.getByLabelText('Password'), 'Kaveri-River-Monsoon-26');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText('Home page')).toBeInTheDocument();
  });

  it('sends a new account to choose its own password first', async () => {
    fakeServer({
      'GET /api/v1/auth/me': notSignedIn,
      'GET /api/v1/auth/csrf': { status: 204 },
      'POST /api/v1/auth/login': {
        status: 200,
        body: { next: 'SIGNED_IN', me: aUser({ stage: 'MUST_CHANGE_PASSWORD', permissions: [] }) },
      },
    });
    renderLogin('/login?next=%2Fpharmacy');

    await userEvent.type(await screen.findByLabelText('Username'), 'reception1');
    await userEvent.type(screen.getByLabelText('Password'), 'Temporary-Pass-2026');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText('Password page')).toBeInTheDocument();
  });

  it('asks for the code from the phone, then a recovery code if chosen', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': notSignedIn,
      'GET /api/v1/auth/csrf': { status: 204 },
      'POST /api/v1/auth/login': { status: 200, body: { next: 'TWO_STEP' } },
      'POST /api/v1/auth/two-step': [
        apiError(
          401,
          'TWO_STEP_INVALID',
          'That code is not right. Check the time on your phone and try again.',
        ),
        {
          status: 200,
          body: { next: 'SIGNED_IN', me: aUser({ role: { code: 'ADMIN', name: 'Admin' } }) },
        },
      ],
    });
    renderLogin();

    await userEvent.type(await screen.findByLabelText('Username'), 'admin1');
    await userEvent.type(screen.getByLabelText('Password'), 'Kaveri-River-Monsoon-26');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByRole('heading', { name: 'Two-step sign-in' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /verify/i }));
    expect(await screen.findByText('Enter the 6-digit code from your app.')).toBeInTheDocument();

    await userEvent.type(screen.getByLabelText('Code'), '123456');
    await userEvent.click(screen.getByRole('button', { name: /verify/i }));
    expect(await screen.findByRole('alert')).toHaveTextContent('That code is not right.');

    await userEvent.click(screen.getByRole('button', { name: 'Use a recovery code' }));
    await userEvent.type(screen.getByLabelText('Recovery code'), 'ABCDE-FGHJK');
    await userEvent.click(screen.getByRole('button', { name: /verify/i }));

    expect(await screen.findByText('Home page')).toBeInTheDocument();
    const answers = calls.filter((c) => c.path === '/api/v1/auth/two-step').map((c) => c.body);
    expect(answers).toEqual([{ code: '123456' }, { recoveryCode: 'ABCDE-FGHJK' }]);
  });

  it('starts again from the password when the two-step window has passed', async () => {
    fakeServer({
      'GET /api/v1/auth/me': notSignedIn,
      'GET /api/v1/auth/csrf': { status: 204 },
      'POST /api/v1/auth/login': { status: 200, body: { next: 'TWO_STEP' } },
      'POST /api/v1/auth/two-step': notSignedIn,
    });
    renderLogin();

    await userEvent.type(await screen.findByLabelText('Username'), 'admin1');
    await userEvent.type(screen.getByLabelText('Password'), 'Kaveri-River-Monsoon-26');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));
    await userEvent.type(await screen.findByLabelText('Code'), '123456');
    await userEvent.click(screen.getByRole('button', { name: /verify/i }));

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('The sign-in took too long.');
  });

  it('explains how passwords are reset', async () => {
    fakeServer({ 'GET /api/v1/auth/me': notSignedIn, 'GET /api/v1/auth/csrf': { status: 204 } });
    renderLogin();

    await userEvent.click(await screen.findByRole('button', { name: 'Forgot password?' }));

    const dialog = await screen.findByRole('dialog', { name: 'Reset your password' });
    expect(dialog).toHaveTextContent('passwords are reset by the hospital administrator');
    await userEvent.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
});
