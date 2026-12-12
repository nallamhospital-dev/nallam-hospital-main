import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { TwoStepSetupPage } from './TwoStepSetupPage';

const codes = Array.from({ length: 10 }, (_, i) => `ABCDE-FGH${String(i).padStart(2, '2')}`);

describe('TwoStepSetupPage', () => {
  it('shows the QR and key, then the recovery codes once, then opens the app', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ stage: 'MUST_SET_UP_TWO_STEP', permissions: [] }),
      },
      'POST /api/v1/me/two-step/setup': {
        status: 200,
        body: { qrImage: 'data:image/svg+xml;base64,PHN2Zy8+', manualKey: 'ABCD EFGH IJKL MNOP' },
      },
      'POST /api/v1/me/two-step/confirm': [
        apiError(
          401,
          'TWO_STEP_INVALID',
          'That code is not right. Check the time on your phone and try again.',
        ),
        { status: 200, body: { recoveryCodes: codes, me: aUser({ twoStepEnabled: true }) } },
      ],
    });
    renderRoutes(
      [
        { path: '/profile/two-step', element: <TwoStepSetupPage /> },
        { path: '/home', element: <p>Home page</p> },
      ],
      '/profile/two-step',
    );

    expect(await screen.findByText('ABCD EFGH IJKL MNOP')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /QR code/ })).toHaveAttribute(
      'src',
      'data:image/svg+xml;base64,PHN2Zy8+',
    );

    await userEvent.type(screen.getByLabelText('Code from the app'), '000000');
    await userEvent.click(screen.getByRole('button', { name: 'Turn on two-step sign-in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('That code is not right.');

    await userEvent.type(screen.getByLabelText('Code from the app'), '123456');
    await userEvent.click(screen.getByRole('button', { name: 'Turn on two-step sign-in' }));

    const list = await screen.findByRole('list', { name: 'Recovery codes' });
    expect(list.querySelectorAll('li')).toHaveLength(10);
    await userEvent.click(screen.getByRole('button', { name: /I have saved them/ }));
    expect(await screen.findByText('Home page')).toBeInTheDocument();
    expect(calls.filter((c) => c.path === '/api/v1/me/two-step/setup')).toHaveLength(1);
  });
});
