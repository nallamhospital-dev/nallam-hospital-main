import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { aBill, profile } from '../fixtures';
import { NewBillPage } from './NewBillPage';

const routes = [
  { path: '/billing/new', element: <NewBillPage /> },
  { path: '/billing/print/:id', element: <p>Print page</p> },
  { path: '/billing/bills/:id', element: <p>Bill page</p> },
];
const me = { status: 200, body: aUser({ permissions: ['hbill.create', 'hbill.collect'] }) };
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
const tariff = {
  status: 200,
  body: [{ id: 5, code: 'SRV-ECG', name: 'ECG', group: 'Investigations', rate: 300 }],
};

async function pickPatientAndService() {
  await userEvent.type(await screen.findByLabelText('Find patient'), 'Sam');
  await userEvent.click(await screen.findByRole('button', { name: /Sample Patient/ }));
  await userEvent.type(screen.getByLabelText('Find service'), 'ecg');
  await userEvent.click(await screen.findByRole('button', { name: /ECG/ }));
}

describe('NewBillPage', () => {
  it('bills a service, collects in cash and goes straight to the printout', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/print-profile': profile,
      'GET /api/v1/patients?page=0&q=Sam': patients,
      'GET /api/v1/bills/tariff?q=ecg': tariff,
      'POST /api/v1/bills': { status: 201, body: aBill({ id: 9 }) },
    });
    renderRoutes(routes, '/billing/new');
    await pickPatientAndService();
    await userEvent.click(screen.getByRole('button', { name: /Create bill, collect & print/ }));
    expect(await screen.findByText('Print page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/bills');
    expect(post?.body).toMatchObject({
      patientId: 1,
      requestedBy: 'PATIENT',
      lines: [{ tariffId: 5, qty: 1 }],
      payment: [{ mode: 'CASH', amount: '300.00' }],
    });
  });

  it('offers no discount and saves an unpaid bill without one (D-050)', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/print-profile': profile,
      'GET /api/v1/patients?page=0&q=Sam': patients,
      'GET /api/v1/bills/tariff?q=ecg': tariff,
      'POST /api/v1/bills': { status: 201, body: aBill({ id: 9, status: 'UNPAID', paid: 0 }) },
    });
    renderRoutes(routes, '/billing/new');
    await pickPatientAndService();
    expect(screen.queryByLabelText(/Discount/)).not.toBeInTheDocument();
    expect(screen.queryByText(/discount/i)).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('checkbox', { name: 'Collect now' }));
    await userEvent.click(screen.getByRole('button', { name: /^Create bill$/ }));
    expect(await screen.findByText('Print page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/bills');
    expect(post?.body).not.toHaveProperty('discount');
    expect(post?.body).not.toHaveProperty('discountReason');
    expect(post?.body).not.toHaveProperty('payment');
  });

  it('bills a doctor-advised service by reusing its request (D-056)', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/print-profile': profile,
      'GET /api/v1/patients?page=0&q=Sam': patients,
      'GET /api/v1/orders/advised?patientId=1': {
        status: 200,
        body: [
          {
            id: 42,
            kind: 'SERVICE',
            status: 'REQUESTED',
            tariffId: 5,
            code: 'SRV-ECG',
            name: 'ECG',
            category: 'INVESTIGATION',
            rate: 300,
            patientId: 1,
            patientUhid: 'NH-UH-000123',
            patientName: 'Sample Patient',
            patientGender: 'M',
            patientAge: '45y',
            doctor: 'Dr. Rao',
            orderNo: 'ORD-000042',
            orderedAt: '2026-12-16T09:00:00',
            orderedBy: 'Kavya',
            billId: null,
            billNo: null,
            access: 'Not billed',
            accessTone: 'danger',
            ready: false,
            completedAt: null,
            completedBy: null,
            notes: null,
          },
        ],
      },
      'POST /api/v1/bills': { status: 201, body: aBill({ id: 9 }) },
    });
    renderRoutes(routes, '/billing/new');
    await userEvent.type(await screen.findByLabelText('Find patient'), 'Sam');
    await userEvent.click(await screen.findByRole('button', { name: /Sample Patient/ }));
    expect(await screen.findByText(/Advised by the/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /ECG.*Add/ }));
    expect(screen.queryByText(/Advised by the/)).toBeNull();
    await userEvent.click(screen.getByRole('button', { name: /Create bill, collect & print/ }));
    expect(await screen.findByText('Print page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/bills');
    expect(post?.body).toMatchObject({ lines: [{ tariffId: 5, qty: 1, requestItems: [42] }] });
  });

  it('starts with the patient of the link, and refuses half a service', async () => {
    fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/print-profile': profile,
      'GET /api/v1/patients/1': { status: 200, body: patients.body.rows[0] },
      'GET /api/v1/bills/tariff?q=ecg': tariff,
    });
    renderRoutes(routes, '/billing/new?patient=1');
    expect(await screen.findByText('Sample Patient')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Find service'), 'ecg');
    await userEvent.click(await screen.findByRole('button', { name: /ECG/ }));
    const qty = screen.getByLabelText('Quantity of ECG');
    await userEvent.clear(qty);
    await userEvent.type(qty, '1.5');
    expect(screen.getByRole('button', { name: /Create bill/ })).toBeDisabled();
  });

  it('asks the lab questions and sends the prescription and the consent', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/print-profile': profile,
      'GET /api/v1/patients/1': {
        status: 200,
        body: { ...patients.body.rows[0], gender: 'F', ageYears: 28 },
      },
      'GET /api/v1/bills/tariff?q=ecg': {
        status: 200,
        body: [{ id: 5, code: 'HIV', name: 'HIV ECG', group: 'Lab', rate: 500 }],
      },
      'GET /api/v1/bills/lab-tests?tariffIds=5': {
        status: 200,
        body: [
          {
            tariffId: 5,
            sampleType: 'Blood (Plain)',
            tatHours: 2,
            rxRequired: true,
            consentRequired: true,
            pregnancyRange: true,
          },
        ],
      },
      'POST /api/v1/lab/prescriptions?patientId=1': {
        status: 201,
        body: { fileId: 77, name: 'rx.pdf' },
      },
      'POST /api/v1/bills': { status: 201, body: aBill({ id: 9 }) },
    });
    renderRoutes(routes, '/billing/new?patient=1');
    await userEvent.type(await screen.findByLabelText('Find service'), 'ecg');
    await userEvent.click(await screen.findByRole('button', { name: /HIV/ }));
    expect(await screen.findByRole('alert')).toHaveTextContent(/needs a doctor/);
    await userEvent.click(screen.getByRole('button', { name: /Outside doctor/ }));
    await userEvent.type(screen.getByLabelText(/Outside doctor/), 'Dr. Kumar');
    await userEvent.upload(
      screen.getByLabelText('Upload photo / PDF'),
      new File(['%PDF'], 'rx.pdf', { type: 'application/pdf' }),
    );
    expect(await screen.findByText('rx.pdf')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Urgent' }));
    await userEvent.click(screen.getByRole('button', { name: 'Yes' }));
    await userEvent.type(screen.getByLabelText('Clinical notes'), 'fasting 12 h');
    await userEvent.type(screen.getByLabelText(/Counselled by/), 'Mary');
    await userEvent.click(screen.getByRole('checkbox', { name: /counselling done/ }));
    await userEvent.click(screen.getByRole('checkbox', { name: /Signed consent/ }));
    await userEvent.click(screen.getByRole('button', { name: /Create bill, collect & print/ }));
    expect(await screen.findByText('Print page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/bills');
    expect(post?.body).toMatchObject({
      requestedBy: 'OUTSIDE',
      lab: {
        priority: 'URGENT',
        clinicalNotes: 'fasting 12 h',
        prescriptionFileId: 77,
        consent: { counsellor: 'Mary', preTestDone: true, signed: true },
        pregnant: true,
      },
    });
  });

  it('sends the hospital doctor who asked', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/print-profile': profile,
      'GET /api/v1/patients?page=0&q=Sam': patients,
      'GET /api/v1/bills/tariff?q=ecg': tariff,
      'GET /api/v1/bills/lab-tests?tariffIds=5': { status: 200, body: [] },
      'GET /api/v1/bills/doctors': {
        status: 200,
        body: [{ id: 3, name: 'Dr. Rao', department: 'General Medicine' }],
      },
      'POST /api/v1/bills': { status: 201, body: aBill({ id: 9 }) },
    });
    renderRoutes(routes, '/billing/new');
    await pickPatientAndService();
    await userEvent.click(screen.getByRole('button', { name: 'Our doctor' }));
    await userEvent.selectOptions(screen.getByLabelText(/^Doctor/), '3');
    await userEvent.click(screen.getByRole('button', { name: /Create bill, collect & print/ }));
    expect(await screen.findByText('Print page')).toBeInTheDocument();
    const post = calls.find((c) => c.method === 'POST' && c.path === '/api/v1/bills');
    expect(post?.body).toMatchObject({ requestedBy: 'DOCTOR', doctorId: 3 });
    expect(post?.body).not.toHaveProperty('lab');
  });
});
