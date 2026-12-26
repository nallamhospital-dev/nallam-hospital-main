import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aLabTest } from '../fixtures';
import { LabTestEditorPage } from './LabTestEditorPage';

const routes = [
  { path: '/lab/tests', element: <p>List</p> },
  { path: '/lab/tests/new', element: <LabTestEditorPage /> },
  { path: '/lab/tests/:id', element: <LabTestEditorPage /> },
];
const me = (...permissions: string[]) => ({ status: 200, body: aUser({ permissions }) });
const history = {
  status: 200,
  body: [
    {
      version: 1,
      changes: ['Price ₹: 300 → 350'],
      reason: 'Rate card',
      at: '2026-12-26T10:00:00',
      by: 'Asha Admin',
    },
  ],
};

describe('LabTestEditorPage', () => {
  it('asks for a reason, confirms the new price and saves the change', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me('labtest.view', 'labtest.manage'),
      'GET /api/v1/lab/tests/11': { status: 200, body: aLabTest() },
      'GET /api/v1/lab/tests/11/versions': history,
      'PUT /api/v1/lab/tests/11': {
        status: 200,
        body: aLabTest({ version: 2, test: { price: 400 } }),
      },
    });
    renderRoutes(routes, '/lab/tests/11');
    expect(await screen.findByText('Price ₹: 300 → 350')).toBeInTheDocument();
    const price = screen.getByLabelText(/Price/);
    await userEvent.clear(price);
    await userEvent.type(price, '400');
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled();
    await userEvent.type(screen.getByLabelText('Reason for this change'), 'New rates');
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Yes, change price' }));
    expect(await screen.findByText(/Version 2/)).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'PUT')?.body).toMatchObject({
      version: 1,
      reason: 'New rates',
      test: { code: 'CBC', price: '400' },
    });
  });

  it('adds a test with a text result', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me('labtest.view', 'labtest.manage'),
      'POST /api/v1/lab/tests': { status: 201, body: aLabTest({ id: 20 }) },
      'GET /api/v1/lab/tests/20': { status: 200, body: aLabTest({ id: 20 }) },
      'GET /api/v1/lab/tests/20/versions': history,
    });
    renderRoutes(routes, '/lab/tests/new');
    await userEvent.type(await screen.findByLabelText(/Test name/), 'Stool Test');
    await userEvent.type(screen.getByLabelText(/Short code/), 'stool');
    await userEvent.type(screen.getByLabelText(/Department/), 'Clinical Pathology');
    await userEvent.type(screen.getByLabelText(/Price/), '120');
    await userEvent.selectOptions(screen.getByLabelText(/Sample type/), 'Stool');
    await userEvent.click(screen.getByRole('button', { name: /Text result/ }));
    await userEvent.type(screen.getByLabelText('Row 2 name'), 'Ova');
    await userEvent.type(screen.getByLabelText('Row 2 normal result'), 'Not seen');
    await userEvent.click(screen.getByRole('button', { name: 'Move row 2 up' }));
    await userEvent.click(screen.getByRole('button', { name: 'Remove row 2' }));
    await userEvent.click(screen.getByRole('button', { name: 'Add test' }));
    expect(await screen.findByText('Rate card')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toMatchObject({
      code: 'STOOL',
      container: 'URINE',
      parameters: [{ name: 'Ova', kind: 'TEXT', expected: 'Not seen' }],
    });
  });

  it('stops a test with a reason', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me('labtest.view', 'labtest.manage'),
      'GET /api/v1/lab/tests/11': { status: 200, body: aLabTest() },
      'GET /api/v1/lab/tests/11/versions': history,
      'POST /api/v1/lab/tests/11/stop': {
        status: 200,
        body: aLabTest({ version: 2, active: false }),
      },
    });
    renderRoutes(routes, '/lab/tests/11');
    await userEvent.click(await screen.findByRole('button', { name: 'Stop offering this test' }));
    await userEvent.type(screen.getByLabelText(/^Reason \*/), 'No kits');
    await userEvent.click(screen.getByRole('button', { name: 'Stop test' }));
    expect(
      await screen.findByRole('button', { name: 'Offer this test again' }),
    ).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toEqual({ version: 1, reason: 'No kits' });
  });

  it('is only for reading without the responsibility', async () => {
    fakeServer({
      'GET /api/v1/auth/me': me('labtest.view'),
      'GET /api/v1/lab/tests/11': { status: 200, body: aLabTest() },
      'GET /api/v1/lab/tests/11/versions': history,
    });
    renderRoutes(routes, '/lab/tests/11');
    expect(await screen.findByLabelText(/Test name/)).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Save changes' })).toBeNull();
    expect(screen.queryByRole('button', { name: /Stop offering/ })).toBeNull();
  });
});
