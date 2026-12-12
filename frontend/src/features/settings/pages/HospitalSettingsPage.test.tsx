import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { apiError, fakeServer } from '@/test/fakeServer';
import { renderRoutes } from '@/test/renderApp';
import { HospitalSettingsPage } from './HospitalSettingsPage';

const URL = '/api/v1/settings/hospital';
const values = [
  { key: 'hospital.name', value: 'Nallam Hospital', version: 2 },
  { key: 'hospital.city', value: 'Hosur, Tamil Nadu', version: 0 },
  { key: 'hospital.tagline', value: 'Hospital Management System', version: 0 },
  { key: 'hospital.bannerTitle', value: 'Hospital Management System', version: 0 },
  { key: 'hospital.bannerSubtitle', value: 'Billing, pharmacy, lab', version: 0 },
  { key: 'hospital.address', value: '', version: 0 },
  { key: 'hospital.phone', value: '', version: 0 },
  { key: 'hospital.gstin', value: '', version: 4 },
  { key: 'hospital.drugLicence', value: '', version: 0 },
  { key: 'hospital.establishmentRegNo', value: '', version: 0 },
];

function renderPage() {
  renderRoutes([{ path: '/settings', element: <HospitalSettingsPage /> }], '/settings');
}

describe('HospitalSettingsPage', () => {
  it('sends only what changed, with the version it was read at', async () => {
    const calls = fakeServer({
      [`GET ${URL}`]: { status: 200, body: values },
      [`PATCH ${URL}`]: { status: 200, body: values },
    });
    renderPage();

    const name = await screen.findByLabelText('Hospital Name');
    await userEvent.clear(name);
    await userEvent.type(name, 'Nallam Multispeciality Hospital');
    await userEvent.type(screen.getByLabelText('GSTIN'), '33abcde1234f1z5');
    await userEvent.click(screen.getByRole('button', { name: 'Save settings' }));

    expect(await screen.findByText(/Settings saved/)).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'PATCH')?.body).toEqual({
      changes: [
        { key: 'hospital.name', value: 'Nallam Multispeciality Hospital', version: 2 },
        { key: 'hospital.gstin', value: '33ABCDE1234F1Z5', version: 4 },
      ],
    });
  });

  it('shows the approved logo but offers no way to upload or remove it', async () => {
    fakeServer({ [`GET ${URL}`]: { status: 200, body: values } });
    renderPage();

    await screen.findByLabelText('Hospital Name');
    expect(screen.getByRole('img', { name: 'Nallam Hospital' })).toHaveAttribute(
      'src',
      expect.stringContaining('nallam-logo'),
    );
    expect(screen.queryByRole('button', { name: /upload logo|remove/i })).not.toBeInTheDocument();
    expect(document.querySelector('input[type="file"]')).toBeNull();
  });

  it('stops a wrong GSTIN before saving', async () => {
    const calls = fakeServer({ [`GET ${URL}`]: { status: 200, body: values } });
    renderPage();
    await userEvent.type(await screen.findByLabelText('GSTIN'), '33ABC');
    await userEvent.click(screen.getByRole('button', { name: 'Save settings' }));
    expect(await screen.findByText(/A GSTIN has 15 characters/)).toBeInTheDocument();
    expect(calls.some((c) => c.method === 'PATCH')).toBe(false);
  });

  it('explains when someone else saved first', async () => {
    fakeServer({
      [`GET ${URL}`]: { status: 200, body: values },
      [`PATCH ${URL}`]: apiError(409, 'STALE_VERSION', 'Changed by someone else.'),
    });
    renderPage();
    await userEvent.type(await screen.findByLabelText('Phone'), '04344 123456');
    await userEvent.click(screen.getByRole('button', { name: 'Save settings' }));
    expect(await screen.findByText(/Someone else saved these settings/)).toBeInTheDocument();
  });
});
