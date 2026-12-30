import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import type { LabReport } from '../reports';
import { LabReportPage } from './LabReportPage';

const report: LabReport = {
  visitId: 7,
  sid: '00000042',
  locked: false,
  superseded: false,
  confidential: false,
  copies: 1,
  patientName: 'Sample Patient',
  uhid: 'NH-UH-000123',
  gender: 'M',
  ageText: '45y',
  pregnant: null,
  doctor: null,
  cameBy: 'SELF',
  collectedAt: '2026-12-30T09:00:00',
  receivedAt: '2026-12-30T09:10:00',
  reportedAt: '2026-12-30T10:00:00',
  establishmentRegNo: 'TN-123',
  tests: [
    {
      orderItemId: 31,
      name: 'Blood count',
      department: 'Haematology',
      sampleType: 'Blood (EDTA)',
      method: null,
      note: null,
      reportNo: 'LR-2026-00001',
      rows: [
        {
          name: 'Haemoglobin',
          value: '6.2',
          unit: 'g/dL',
          range: '13 – 17',
          flag: 'LL',
          amended: true,
        },
      ],
      calls: [{ toName: 'Dr. Kumar', by: 'Lab One', at: '2026-12-30T09:50:00' }],
      amendments: [
        {
          no: 1,
          reason: 'Typing error',
          changes: [{ name: 'Haemoglobin', from: '14', to: '6.2' }],
          by: 'Dr. Rao',
          at: '2026-12-30T12:00:00',
          replaced: '2026-12-30T10:00:00',
        },
      ],
      testedBy: 'Lab One',
      signer: 'Dr. Rao — MD (Pathology), Reg. No. TNMC 1',
      signature: false,
      signedAt: '2026-12-30T12:00:00',
    },
  ],
  pending: ['Thyroid'],
};
const routes = [{ path: '/lab/visits/:id/report', element: <LabReportPage /> }];
const me = { status: 200, body: aUser({ permissions: ['lab.view'] }) };

describe('LabReportPage', () => {
  it('prints an amended partial report as a duplicate and counts the print first', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/lab/reports/visits/7': { status: 200, body: report },
      'POST /api/v1/lab/reports/visits/7/printed': { status: 204, body: undefined },
    });
    const print = vi.spyOn(window, 'print').mockImplementation(() => undefined);
    renderRoutes(routes, '/lab/visits/7/report');
    expect(await screen.findByText('LABORATORY REPORT (PARTIAL) — AMENDED')).toBeInTheDocument();
    expect(screen.getByText(/printed 1 time before/)).toBeInTheDocument();
    expect(screen.getByText(/LL \(critical\)/)).toBeInTheDocument();
    expect(screen.getByText(/Critical value informed to Dr. Kumar/)).toBeInTheDocument();
    expect(screen.getByText(/Haemoglobin 14 → 6.2/)).toBeInTheDocument();
    expect(screen.getByText(/Pending: Thyroid/)).toBeInTheDocument();
    expect(screen.getByText('MD (Pathology), Reg. No. TNMC 1')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Print/ }));
    expect(await screen.findByText(/printed 2 times before/)).toBeInTheDocument();
    expect(print).toHaveBeenCalledTimes(1);
    expect(calls.filter((c) => c.method === 'POST')).toHaveLength(1);
    print.mockRestore();
  });

  it('shows only a lock for a confidential report outside the lab', async () => {
    fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/lab/reports/visits/7': {
        status: 200,
        body: { ...report, locked: true, patientName: null, tests: [] },
      },
    });
    renderRoutes(routes, '/lab/visits/7/report');
    expect(await screen.findByText('Confidential report')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Print/ })).not.toBeInTheDocument();
  });
});
