import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aCurrent, aReport, aShiftRow } from '../fixtures';
import { MyShiftPage } from './MyShiftPage';

const routes = [
  { path: '/shifts', element: <MyShiftPage /> },
  { path: '/shifts/:id', element: <p>Shift report</p> },
];
const me = { status: 200, body: aUser({ permissions: ['shift.own', 'hospital.closing'] }) };

describe('MyShiftPage', () => {
  it('starts a shift with the suggested float counted note by note', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/shifts/current': [
        { status: 200, body: aCurrent() },
        { status: 200, body: aCurrent({ shift: aReport() }) },
      ],
      'GET /api/v1/shifts/mine': { status: 200, body: [] },
      'POST /api/v1/shifts': { status: 201, body: aReport() },
    });
    renderRoutes(routes, '/shifts');
    await userEvent.click(await screen.findByRole('button', { name: /Start shift/ }));
    expect(screen.getByText(/Standard opening float is/)).toBeInTheDocument();
    expect(screen.getByLabelText('Number of ₹500')).toHaveValue(2);
    await userEvent.type(screen.getByLabelText('Number of ₹100'), '1');
    await userEvent.click(
      screen.getAllByRole('button', { name: /Start shift/ }).at(-1) as HTMLElement,
    );
    expect(await screen.findByText('Expected Cash in Drawer')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/shifts');
    expect(post?.body).toEqual({ slotName: 'Morning', count: { '500': 2, '100': 1 } });
  });

  it('shows the live totals and closes with the difference worked out', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/shifts/current': { status: 200, body: aCurrent({ shift: aReport() }) },
      'GET /api/v1/shifts/mine': { status: 200, body: [aShiftRow()] },
      'POST /api/v1/shifts/11/close': [
        apiError(422, 'NOTE_REQUIRED', 'Write a note: the difference is more than ₹50.00.'),
        { status: 200, body: aReport() },
      ],
    });
    renderRoutes(routes, '/shifts');
    expect(await screen.findByText('₹1,100.00')).toBeInTheDocument();
    expect(screen.getByText('RCT-2026-000001')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Close shift & hand over/ }));
    await userEvent.type(screen.getByLabelText('Number of ₹500'), '2');
    expect(screen.getByText('-₹100.00')).toBeInTheDocument();
    await userEvent.selectOptions(screen.getByLabelText('Hand the cash to'), '7');
    await userEvent.click(screen.getByRole('button', { name: /^Close shift$/ }));
    expect(await screen.findByText(/Write a note/)).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText(/^Note/), 'Paid the courier');
    await userEvent.click(screen.getByRole('button', { name: /^Close shift$/ }));
    expect(await screen.findByText('Shift report')).toBeInTheDocument();
    const posts = calls.filter((c) => c.path === '/api/v1/shifts/11/close');
    expect(posts.at(-1)?.body).toEqual({
      version: 0,
      count: { '500': 2 },
      handoverTo: 7,
      note: 'Paid the courier',
    });
  });

  it('asks to answer a handover before a new shift starts', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/shifts/current': {
        status: 200,
        body: aCurrent({
          pendingHandover: {
            shift: aShiftRow({
              id: 9,
              userName: 'Priya Venkatesh',
              status: 'HANDOVER_PENDING',
              closedAt: '2026-12-13T14:00:00',
              handoverAmount: 2350,
            }),
            count: { '500': 4, '200': 1, '100': 1, '50': 1 },
          },
        }),
      },
      'GET /api/v1/shifts/mine': { status: 200, body: [] },
      'POST /api/v1/shifts/9/handover/accept': { status: 200, body: aReport() },
    });
    renderRoutes(routes, '/shifts');
    expect(await screen.findByText(/Priya Venkatesh handed over ₹2,350.00/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Start shift/ }));
    expect(screen.getByText('Amount handed over')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Accept cash/ }));
    await screen.findByText(/accepted/);
    expect(calls.some((c) => c.path === '/api/v1/shifts/9/handover/accept')).toBe(true);
  });
});
