import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aLabTest } from '../fixtures';
import { LabTestsPage } from './LabTestsPage';

const open = (permissions: string[]) => {
  fakeServer({
    'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions }) },
    'GET /api/v1/lab/tests': {
      status: 200,
      body: [
        aLabTest(),
        aLabTest({
          id: 12,
          test: {
            code: 'HIV',
            name: 'HIV Antibody',
            department: 'Serology',
            rxRequired: true,
            consentRequired: true,
          },
        }),
        aLabTest({ id: 13, active: false, test: { code: 'WIDAL', name: 'Widal Test' } }),
      ],
    },
  });
  renderRoutes(
    [
      { path: '/lab/tests', element: <LabTestsPage /> },
      { path: '/lab/tests/:id', element: <p>Editor</p> },
    ],
    '/lab/tests',
  );
};

describe('LabTestsPage', () => {
  it('lists the offered tests and narrows them by status, department and search', async () => {
    open(['labtest.view', 'labtest.manage']);
    expect(await screen.findByText('Complete Blood Count')).toBeInTheDocument();
    expect(screen.queryByText('Widal Test')).toBeNull();
    expect(screen.getByText('Consent')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Serology' }));
    expect(screen.queryByText('Complete Blood Count')).toBeNull();
    await userEvent.click(screen.getByRole('button', { name: 'All departments' }));
    await userEvent.click(screen.getByRole('button', { name: /^Stopped/ }));
    expect(screen.getByText('Widal Test')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Find test'), 'zzz');
    expect(screen.getByText('No test matches')).toBeInTheDocument();
  });

  it('opens a test, and shows no Add button to a reader', async () => {
    open(['labtest.view']);
    await userEvent.click(await screen.findByRole('link', { name: 'Complete Blood Count' }));
    expect(await screen.findByText('Editor')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Add test/ })).toBeNull();
  });
});
