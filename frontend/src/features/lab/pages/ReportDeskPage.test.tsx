import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { csvCell } from '../csv';
import type { DeskLine, NotifiableCase } from '../reports';
import { NotifiablePage } from './NotifiablePage';
import { ReportDeskPage } from './ReportDeskPage';

const me = { status: 200, body: aUser({ permissions: ['lab.view', 'lab.work', 'lab.deliver'] }) };
const line = (over: Partial<DeskLine>): DeskLine => ({
  id: 7,
  sid: '00000042',
  patientName: 'Ready Patient',
  uhid: 'NH-UH-000123',
  mobile: '9876543210',
  doctor: null,
  tests: 'CBC',
  confidential: false,
  status: 'READY',
  uncollected: false,
  amendedSinceHandover: false,
  due: 0,
  createdAt: '2026-12-30T09:00:00',
  readyAt: '2026-12-30T10:00:00',
  handedOverAt: null,
  handedToName: null,
  ...over,
});

describe('Report desk and register', () => {
  it('sorts reports into tabs and shows what is due', async () => {
    fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/lab/reports': {
        status: 200,
        body: [
          line({ due: 200 }),
          line({ id: 8, sid: '00000043', patientName: 'Old Patient', uncollected: true }),
          line({ id: 9, sid: '00000044', patientName: 'Waiting Patient', status: 'PARTIAL' }),
        ],
      },
    });
    renderRoutes([{ path: '/', element: <ReportDeskPage /> }], '/');
    expect(await screen.findByText('Ready Patient')).toBeInTheDocument();
    expect(screen.getByText('₹200.00 due')).toBeInTheDocument();
    expect(screen.queryByText('Waiting Patient')).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Partial/ }));
    expect(screen.getByText('Waiting Patient')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Not collected/ }));
    expect(screen.getByText('Old Patient')).toBeInTheDocument();
    expect(screen.queryByText('Ready Patient')).not.toBeInTheDocument();
  });

  it('records the portal ID of a notifiable case', async () => {
    const c: NotifiableCase = {
      orderItemId: 31,
      visitId: 7,
      sid: '00000042',
      patientName: 'Sample Patient',
      uhid: null,
      gender: 'M',
      mobile: null,
      test: 'Sputum AFB',
      result: 'AFB: Seen 1+',
      program: 'TB',
      status: 'PENDING',
      overdue: true,
      positiveAt: '2026-12-30T10:00:00',
      dueAt: '2026-12-31T10:00:00',
      portalRef: null,
      note: null,
      reportedBy: null,
      reportedAt: null,
    };
    const calls = fakeServer({
      'GET /api/v1/auth/me': me,
      'GET /api/v1/lab/notifiables': { status: 200, body: [c] },
      'POST /api/v1/lab/notifiables/31/reported': {
        status: 200,
        body: [{ ...c, status: 'REPORTED', overdue: false, portalRef: 'NIK-1' }],
      },
    });
    renderRoutes([{ path: '/', element: <NotifiablePage /> }], '/');
    expect(await screen.findByText('Overdue')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Mark reported/ }));
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled();
    await userEvent.type(screen.getByLabelText(/Portal ID/), 'NIK-1');
    await userEvent.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('Nothing to report')).toBeInTheDocument();
    expect(calls.find((x) => x.method === 'POST')?.body).toEqual({ portalRef: 'NIK-1', note: '' });
  });

  it('never lets a spreadsheet run a name as a formula', () => {
    expect(csvCell('=HYPERLINK("x")')).toBe('"\'=HYPERLINK(""x"")"');
    expect(csvCell('Rao, K')).toBe('"Rao, K"');
    expect(csvCell(null)).toBe('');
  });
});
