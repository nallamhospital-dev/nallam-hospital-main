import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import type { ResultRow, ResultTest, ResultVisit } from '../results';
import { LabVisitPage } from './LabVisitPage';

const hb: ResultRow = {
  name: 'Haemoglobin',
  kind: 'NUM',
  unit: 'g/dL',
  low: 13,
  high: 17,
  critLow: 7,
  critHigh: 20,
  range: '13 – 17',
  expected: null,
  value: null,
  flag: '',
  previous: '14.1',
};

const test = (over: Partial<ResultTest>): ResultTest => ({
  orderItemId: 31,
  code: 'CBC',
  name: 'Blood count',
  tubeCode: '00000042-1',
  hidden: false,
  collected: true,
  received: true,
  status: 'SAMPLE_COLLECTED',
  rows: [hb],
  enteredBy: null,
  enteredAt: null,
  critical: false,
  version: 0,
  corrections: [],
  ...over,
});

const visit = (t: ResultTest): ResultVisit => ({
  id: 7,
  sid: '00000042',
  patientId: 1,
  patientName: 'Sample Patient',
  uhid: 'NH-UH-000123',
  gender: 'M',
  ageText: '45y',
  pregnant: null,
  tests: [t],
});

const routes = [{ path: '/lab/visits/:id', element: <LabVisitPage /> }];

describe('LabVisitPage', () => {
  it('shows a live critical flag and saves every row of the test', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['lab.view', 'lab.work'] }),
      },
      'GET /api/v1/lab/results/visits/7': { status: 200, body: visit(test({})) },
      'PUT /api/v1/lab/results/orders/31': {
        status: 200,
        body: visit(
          test({
            status: 'RESULTED',
            critical: true,
            version: 0,
            rows: [{ ...hb, value: '6.5', flag: 'LL' }],
          }),
        ),
      },
    });
    renderRoutes(routes, '/lab/visits/7');
    const input = await screen.findByLabelText('Blood count Haemoglobin');
    await userEvent.type(input, '6.5');
    expect(screen.getByText('Critical low')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Save results/ }));
    expect(await screen.findByText('Blood count: results saved.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'PUT')?.body).toEqual({
      version: 0,
      values: { Haemoglobin: '6.5' },
    });
    expect(screen.getByText('Critical value')).toBeInTheDocument();
  });

  it('asks for a reason before a saved result is corrected', async () => {
    const saved = test({
      status: 'RESULTED',
      rows: [{ ...hb, value: '14', flag: '' }],
    });
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['lab.view', 'lab.work'] }),
      },
      'GET /api/v1/lab/results/visits/7': { status: 200, body: visit(saved) },
      'PUT /api/v1/lab/results/orders/31': { status: 200, body: visit(saved) },
    });
    renderRoutes(routes, '/lab/visits/7');
    await userEvent.click(await screen.findByRole('button', { name: /Correct/ }));
    const input = screen.getByLabelText('Blood count Haemoglobin');
    await userEvent.clear(input);
    await userEvent.type(input, '15');
    await userEvent.click(screen.getByRole('button', { name: /Save results/ }));
    await userEvent.type(
      await screen.findByLabelText(/Why are you correcting the result/),
      'Typing error',
    );
    await userEvent.click(screen.getByRole('button', { name: 'Save correction' }));
    await screen.findByText('Blood count: results saved.');
    expect(calls.find((c) => c.method === 'PUT')?.body).toEqual({
      version: 0,
      values: { Haemoglobin: '15' },
      reason: 'Typing error',
    });
  });

  it('receives a tube that is on its way', async () => {
    const onWay = test({ received: false });
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['lab.view', 'lab.work'] }),
      },
      'GET /api/v1/lab/results/visits/7': { status: 200, body: visit(onWay) },
      'POST /api/v1/lab/samples/receive': { status: 200, body: visit(test({})) },
    });
    renderRoutes(routes, '/lab/visits/7');
    expect(await screen.findByText('On the way to the lab')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Receive/ }));
    expect(await screen.findByText('00000042-1 received in the lab.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toEqual({ code: '00000042-1' });
  });
});
