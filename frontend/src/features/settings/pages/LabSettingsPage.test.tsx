import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { LabSettingsPage } from './LabSettingsPage';

const values = [
  { key: 'lab.signatoryOnly', value: 'true', version: 0 },
  { key: 'lab.secondPersonVerification', value: 'true', version: 3 },
  { key: 'lab.criticalCallRequired', value: 'true', version: 0 },
  { key: 'lab.payBeforeHandover', value: 'true', version: 0 },
  { key: 'lab.criticalEscalateMins', value: '15', version: 0 },
  { key: 'lab.notifyWithinHours', value: '24', version: 0 },
  { key: 'lab.reportKeepDays', value: '15', version: 0 },
  { key: 'lab.kitVarianceTolerance', value: '0', version: 0 },
  { key: 'lab.msgReady', value: 'Ready {sid}', version: 0 },
  { key: 'lab.msgAmended', value: 'Corrected {sid}', version: 0 },
  { key: 'lab.msgDoctor', value: 'Doctor {sid}', version: 0 },
  { key: 'lab.msgDoctorAmended', value: 'Doctor again {sid}', version: 0 },
  { key: 'lab.msgRecollect', value: 'Again {sid}', version: 0 },
];

describe('LabSettingsPage', () => {
  it('saves only what changed and refuses a wrong number', async () => {
    const calls = fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['settings.manage'] }) },
      'GET /api/v1/settings/lab': { status: 200, body: values },
      'PATCH /api/v1/settings/lab': { status: 200, body: values },
    });
    renderRoutes([{ path: '/', element: <LabSettingsPage /> }], '/');
    await userEvent.click(
      await screen.findByRole('switch', { name: /Verified by a different person/ }),
    );
    const mins = screen.getByLabelText(/Alert the owner/);
    await userEvent.clear(mins);
    expect(screen.getByRole('button', { name: 'Save lab rules' })).toBeDisabled();
    await userEvent.type(mins, '15');
    const text = screen.getByLabelText('Report ready, to the patient');
    await userEvent.clear(text);
    expect(screen.getByText(/Every message needs/)).toBeInTheDocument();
    await userEvent.type(text, 'Ready {{sid}');
    await userEvent.click(screen.getByRole('button', { name: 'Save lab rules' }));
    expect(await screen.findByText('Lab rules saved.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'PATCH')?.body).toEqual({
      changes: [{ key: 'lab.secondPersonVerification', value: 'false', version: 3 }],
    });
  });
});
