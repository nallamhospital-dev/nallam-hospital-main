import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import type { StockRequest } from '../api';
import { RequestsPage } from './RequestsPage';

const asked: StockRequest = {
  id: 5,
  requestNo: 'REQ-2026-0001',
  place: 'Wards',
  placeCode: 'WARDS',
  status: 'REQUESTED',
  note: null,
  answer: null,
  receiverName: null,
  requestedAt: '2026-12-13T09:00:00',
  requestedBy: 'Nurse Devi',
  issuedAt: null,
  issuedBy: null,
  receivedAt: null,
  mine: false,
  lines: [{ itemId: 9, itemName: 'Paracetamol 500mg', unit: 'TAB', askedQty: 20 }],
  issued: [],
};

describe('RequestsPage', () => {
  it('lets the store give less, with the note it requires', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['stock.issue'] }) },
      'GET /api/v1/store/requests/inbox': [
        { status: 200, body: [asked] },
        { status: 200, body: [{ ...asked, status: 'ISSUED' }] },
      ],
      'POST /api/v1/store/requests/5/issue': { status: 200, body: { ...asked, status: 'ISSUED' } },
    });
    renderRoutes([{ path: '/requests', element: <RequestsPage /> }], '/requests');
    await userEvent.click(await screen.findByRole('button', { name: 'Give' }));
    await userEvent.clear(screen.getByLabelText('Give Paracetamol 500mg'));
    await userEvent.type(screen.getByLabelText('Give Paracetamol 500mg'), '15');
    await userEvent.type(screen.getByLabelText(/Note \(required/), 'Only 15 spare');
    await userEvent.click(screen.getByRole('button', { name: 'Give stock' }));
    expect(await screen.findByText('On the way')).toBeInTheDocument();
    const post = calls.find((c) => c.path === '/api/v1/store/requests/5/issue');
    expect(post?.body).toEqual({
      lines: [{ itemId: 9, qty: 15 }],
      note: 'Only 15 spare',
      receiver: '',
    });
  });
});
