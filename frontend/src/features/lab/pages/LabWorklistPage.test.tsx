import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import type { DeskRow, DeskVisit } from '../desk';
import { LabWorklistPage } from './LabWorklistPage';

const patient = {
  id: 1,
  name: 'Sample Patient',
  uhid: 'NH-UH-000123',
  gender: 'M',
  ageText: '45y',
  allergies: null,
};

const row = (over: Partial<DeskRow>): DeskRow => ({
  id: 7,
  sid: '00000042',
  token: 'L-004',
  tokenStatus: 'WAITING',
  calledAt: null,
  type: 'SELF',
  point: 'OPD',
  priority: 'ROUTINE',
  patient,
  tests: ['CBC', 'CRP'],
  gate: 'Paid',
  gateTone: 'success',
  stage: 'COLLECT',
  tubes: 2,
  collected: 0,
  onTheWay: 0,
  toEnter: 0,
  toVerify: 0,
  critical: false,
  onTheWayCodes: [],
  waitingSince: new Date().toISOString(),
  overTat: false,
  billNo: 'NH-LB-B000001',
  version: 0,
  ...over,
});

const visit = (collected: [string | null, string | null]): DeskVisit => ({
  id: 7,
  sid: '00000042',
  token: 'L-004',
  tokenStatus: 'CALLED',
  type: 'SELF',
  point: 'OPD',
  priority: 'ROUTINE',
  patient,
  doctor: null,
  clinicalNotes: null,
  createdAt: '2026-12-30T09:00:00',
  reportDueAt: '2026-12-30T13:00:00',
  gate: 'Paid',
  gateTone: 'success',
  cleared: true,
  stage: collected.every(Boolean) ? 'RECEIVE' : 'COLLECT',
  billNo: 'NH-LB-B000001',
  tubes: [
    {
      code: '00000042-1',
      container: 'EDTA',
      sampleType: 'Blood (EDTA)',
      tests: ['Complete blood count'],
      testCodes: ['CBC'],
      collectedAt: collected[0],
      receivedAt: null,
    },
    {
      code: '00000042-2',
      container: 'PLAIN',
      sampleType: 'Blood (Plain)',
      tests: ['C-reactive protein'],
      testCodes: ['CRP'],
      collectedAt: collected[1],
      receivedAt: null,
    },
  ],
  version: 1,
});

const me = (permissions: string[]) => ({
  status: 200,
  body: aUser({ permissions }),
});

describe('LabWorklistPage', () => {
  it('calls a token and keeps an unpaid visit behind waiting for payment', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me(['lab.view', 'lab.work']),
      'GET /api/v1/lab/worklist': {
        status: 200,
        body: {
          collect: [row({})],
          receive: [],
          results: [],
          verify: [],
          hold: [row({ id: 9, sid: '00000043', gate: 'Payment pending', stage: 'HOLD' })],
        },
      },
      'POST /api/v1/lab/desk/visits/7/call': { status: 200, body: visit([null, null]) },
    });
    renderRoutes([{ path: '/', element: <LabWorklistPage /> }], '/');
    const table = await screen.findByRole('table');
    expect(within(table).getByText('00000042')).toBeInTheDocument();
    expect(within(table).queryByText('00000043')).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: /Call/ }));
    expect(await screen.findByText(/Token L-004 called/)).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toEqual({ version: 0 });

    await userEvent.click(screen.getByRole('button', { name: /1 waiting for payment/ }));
    expect(await screen.findByText('Payment pending')).toBeInTheDocument();
  });

  it('collects each tube by scan and closes when every tube is in', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me(['lab.view', 'lab.work']),
      'GET /api/v1/lab/worklist': {
        status: 200,
        body: { collect: [row({})], receive: [], results: [], verify: [], hold: [] },
      },
      'GET /api/v1/lab/desk/visits/7': { status: 200, body: visit([null, null]) },
      'POST /api/v1/lab/desk/visits/7/collect': {
        status: 200,
        body: visit(['2026-12-30T09:05:00', '2026-12-30T09:06:00']),
      },
    });
    renderRoutes([{ path: '/', element: <LabWorklistPage /> }], '/');
    await userEvent.click(await screen.findByRole('button', { name: 'Collect' }));
    const scan = await screen.findByLabelText('Scan the tube label');
    await userEvent.type(scan, '00000042-2{Enter}');
    expect(
      await screen.findByText('All tubes collected. Send them to the lab.'),
    ).toBeInTheDocument();
    expect(calls.find((c) => c.path === '/api/v1/lab/desk/visits/7/collect')?.body).toEqual({
      code: '00000042-2',
    });
  });

  it('shows no actions to a user who may only view', async () => {
    fakeServer({
      'GET /api/v1/auth/me': me(['lab.view']),
      'GET /api/v1/lab/worklist': {
        status: 200,
        body: { collect: [row({})], receive: [], results: [], verify: [], hold: [] },
      },
    });
    renderRoutes([{ path: '/', element: <LabWorklistPage /> }], '/');
    await screen.findByText('00000042');
    expect(screen.queryByRole('button', { name: 'Collect' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Call/ })).not.toBeInTheDocument();
  });
});
