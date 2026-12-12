import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { SuppliersPage } from './SuppliersPage';

const supplier = {
  id: 1,
  code: 'SUP-0001',
  name: 'Sri Lakshmi Pharma Distributors',
  contactPerson: 'R. Murugan',
  phone: '+91 94430 12345',
  email: null,
  address: '12 Bagalur Road, Hosur',
  gstNumber: '33AAKFS4821M1Z2',
  drugLicenceNo: null,
  status: 'ACTIVE',
  remarks: null,
  version: 0,
};

describe('SuppliersPage', () => {
  it('checks the GSTIN shape before saving and sends it in capitals', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': {
        status: 200,
        body: aUser({ permissions: ['supplier.view', 'supplier.manage'] }),
      },
      'GET /api/v1/masters/suppliers': { status: 200, body: [] },
      'POST /api/v1/masters/suppliers': { status: 201, body: supplier },
    });
    renderRoutes([{ path: '/suppliers', element: <SuppliersPage /> }], '/suppliers');
    await userEvent.click(await screen.findByRole('button', { name: /Add Supplier/ }));
    await userEvent.type(screen.getByLabelText(/Supplier Name/), supplier.name);
    await userEvent.type(screen.getByLabelText(/Contact Person/), supplier.contactPerson);
    await userEvent.type(screen.getByLabelText(/Phone Number/), supplier.phone);
    await userEvent.type(screen.getByLabelText(/Address/), supplier.address);
    await userEvent.type(screen.getByLabelText(/GST Number/), '33aakfs4821m1y2');
    await userEvent.click(screen.getByRole('button', { name: /Add supplier/ }));
    expect(await screen.findByText(/15-character GSTIN/)).toBeInTheDocument();
    expect(calls.some((c) => c.method === 'POST')).toBe(false);

    const gst = screen.getByLabelText(/GST Number/);
    await userEvent.clear(gst);
    await userEvent.type(gst, '33aakfs4821m1z2');
    await userEvent.click(screen.getByRole('button', { name: /Add supplier/ }));
    await waitFor(() => {
      expect(calls.find((c) => c.method === 'POST')?.body).toMatchObject({
        gstNumber: '33AAKFS4821M1Z2',
        status: 'ACTIVE',
        email: null,
      });
    });
  });

  it('searches the list and is read-only without supplier.manage', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['supplier.view'] }) },
      'GET /api/v1/masters/suppliers': { status: 200, body: [supplier] },
    });
    renderRoutes([{ path: '/suppliers', element: <SuppliersPage /> }], '/suppliers');
    expect(await screen.findByText('SUP-0001')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Add Supplier/ })).not.toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Search suppliers'), 'nobody');
    expect(screen.getByText('No suppliers found')).toBeInTheDocument();
  });
});
