import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import type { ServiceItem } from '../api';
import { ServiceCounterPage } from './ServiceCounterPage';

const item = (id: number, over: Partial<ServiceItem>): ServiceItem => ({
  id,
  kind: 'SERVICE',
  status: 'PAID',
  tariffId: 7,
  code: 'ECG',
  name: `Service ${String(id)}`,
  category: 'INVESTIGATION',
  rate: 300,
  patientId: 1,
  patientUhid: 'NH-UH-000123',
  patientName: `Patient ${String(id)}`,
  patientGender: 'F',
  patientAge: '52y',
  doctor: 'Dr. Rao',
  orderNo: 'ORD-000001',
  orderedAt: '2026-12-16T09:00:00',
  orderedBy: 'Kavya',
  billId: 10,
  billNo: 'NH-OPD-A000010',
  access: 'Paid',
  accessTone: 'success',
  ready: true,
  completedAt: null,
  completedBy: null,
  notes: null,
  ...over,
});

const LIST = [
  item(1, {}),
  item(2, { status: 'BILLED', ready: false, access: 'Payment pending', accessTone: 'warning' }),
  item(3, {
    status: 'REQUESTED',
    ready: false,
    billId: null,
    billNo: null,
    access: 'Not billed',
    accessTone: 'danger',
  }),
];

describe('ServiceCounterPage', () => {
  it('shows only cleared work as ready and the rest under its own zone', async () => {
    fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['orders.view', 'service.work', 'service.request'] }),
      },
      'GET /api/v1/orders/service-worklist': { status: 200, body: LIST },
    });
    renderRoutes([{ path: '/services', element: <ServiceCounterPage /> }], '/services');
    expect(await screen.findByText('Service 1')).toBeInTheDocument();
    expect(screen.queryByText('Service 2')).toBeNull();
    await userEvent.click(screen.getByRole('button', { name: /Waiting Payment/ }));
    expect(screen.getByText('Service 2')).toBeInTheDocument();
    expect(screen.getByText('Payment pending')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Mark done/ })).toBeNull();
    await userEvent.click(screen.getByRole('button', { name: /Advised, Not Billed/ }));
    expect(screen.getByText('Service 3')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Withdraw/ })).toBeInTheDocument();
  });

  it('marks a service done with notes and shows the server refusal', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['orders.view', 'service.work'] }),
      },
      'GET /api/v1/orders/service-worklist': { status: 200, body: LIST },
      'POST /api/v1/orders/items/1/complete': [
        apiError(409, 'NOT_READY', 'Payment pending. Send the patient to the main counter.'),
        { status: 200, body: item(1, { status: 'COMPLETED', ready: false, access: 'Done' }) },
      ],
    });
    renderRoutes([{ path: '/services', element: <ServiceCounterPage /> }], '/services');
    await userEvent.click(await screen.findByRole('button', { name: /Mark done/ }));
    await userEvent.type(screen.getByLabelText('Notes / findings'), 'Normal sinus rhythm');
    await userEvent.click(screen.getByRole('button', { name: /^Done$/ }));
    expect(await screen.findByText(/Send the patient to the main counter/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /^Done$/ }));
    expect(await screen.findByText('Service 1 completed.')).toBeInTheDocument();
    const done = calls.filter((c) => c.path === '/api/v1/orders/items/1/complete');
    expect(done.at(-1)?.body).toEqual({ notes: 'Normal sinus rhythm' });
  });

  it('hides the doctor request and the actions from a user who only views', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['orders.view'] }) },
      'GET /api/v1/orders/service-worklist': { status: 200, body: LIST },
    });
    renderRoutes([{ path: '/services', element: <ServiceCounterPage /> }], '/services');
    expect(await screen.findByText('Service 1')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Doctor Request/ })).toBeNull();
    expect(screen.queryByRole('button', { name: /Mark done/ })).toBeNull();
  });
});
