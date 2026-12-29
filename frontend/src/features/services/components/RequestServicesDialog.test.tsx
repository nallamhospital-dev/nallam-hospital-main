import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { RequestServicesDialog } from './RequestServicesDialog';

const patients = {
  status: 200,
  body: {
    rows: [
      {
        id: 1,
        uhid: 'NH-UH-000123',
        fullName: 'Sample Patient',
        gender: 'M',
        ageYears: 45,
        ageText: '45y',
        mobile: '9876543210',
        address: null,
        city: null,
        allergies: null,
        dob: '1981-01-01',
        registeredAt: '2026-12-01T10:00:00',
      },
    ],
    total: 1,
    page: 0,
    size: 25,
  },
};
const ecg = { id: 5, code: 'SRV-ECG', name: 'ECG', category: 'INVESTIGATION', rate: 300 };

describe('RequestServicesDialog', () => {
  it('sends the advising doctor picked from the master with the services', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['service.request'] }) },
      'GET /api/v1/orders/advising-doctors': {
        status: 200,
        body: [{ id: 9, name: 'Dr. Rao', department: 'General Medicine' }],
      },
      'GET /api/v1/orders/requestable?q=': { status: 200, body: [ecg] },
      'GET /api/v1/patients?page=0&q=Sam': patients,
      'POST /api/v1/orders/requests': {
        status: 201,
        body: { orderId: 3, orderNo: 'ORD-000003', items: 1 },
      },
    });
    const onClose = vi.fn();
    renderRoutes([{ path: '/', element: <RequestServicesDialog onClose={onClose} /> }], '/');
    await userEvent.type(await screen.findByLabelText('Find patient'), 'Sam');
    await userEvent.click(await screen.findByRole('button', { name: /Sample Patient/ }));
    await screen.findByRole('option', { name: /Dr. Rao/ });
    await userEvent.selectOptions(screen.getByLabelText('Doctor'), '9');
    await userEvent.click(await screen.findByRole('checkbox', { name: /ECG/ }));
    await userEvent.click(screen.getByRole('button', { name: /Send for billing/ }));
    expect(await screen.findByText('Sent to the main counter for billing.')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/orders/requests');
    expect(post?.body).toEqual({ patientId: 1, doctorId: 9, lines: [{ tariffId: 5, qty: 1 }] });
    expect(onClose).toHaveBeenCalled();
  });

  it('leaves the doctor empty when none is picked', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['service.request'] }) },
      'GET /api/v1/orders/advising-doctors': { status: 200, body: [] },
      'GET /api/v1/orders/requestable?q=': { status: 200, body: [ecg] },
      'GET /api/v1/patients?page=0&q=Sam': patients,
      'POST /api/v1/orders/requests': {
        status: 201,
        body: { orderId: 4, orderNo: 'ORD-000004', items: 1 },
      },
    });
    renderRoutes([{ path: '/', element: <RequestServicesDialog onClose={vi.fn()} /> }], '/');
    await userEvent.type(await screen.findByLabelText('Find patient'), 'Sam');
    await userEvent.click(await screen.findByRole('button', { name: /Sample Patient/ }));
    await userEvent.click(await screen.findByRole('checkbox', { name: /ECG/ }));
    await userEvent.click(screen.getByRole('button', { name: /Send for billing/ }));
    await screen.findByText('Sent to the main counter for billing.');
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/orders/requests');
    expect(post?.body).toMatchObject({ doctorId: null });
  });
});
