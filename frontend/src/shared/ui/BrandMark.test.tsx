import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { fakeServer } from '@/test/fakeServer';
import { BrandMark } from './BrandMark';

function show(ui: React.ReactElement) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={client}>{ui}</QueryClientProvider>);
}

describe('BrandMark', () => {
  it('puts the logo mark on the badge and reads the hospital name once', async () => {
    fakeServer({
      'GET /api/v1/settings/branding': {
        status: 200,
        body: { 'hospital.name': 'Nallam Hospital' },
      },
    });
    const { container } = show(<BrandMark size="sm" />);

    expect(await screen.findByText('Nallam Hospital')).toHaveClass('brand-name');
    const img = container.querySelector('.brand-badge-logo img');
    expect(img).toHaveAttribute('src', expect.stringContaining('nallam-mark'));
    expect(img).toHaveAttribute('alt', '');
  });

  it('shows the full logo, named for screen readers, on light backgrounds', () => {
    fakeServer({ 'GET /api/v1/settings/branding': { status: 200, body: {} } });
    show(<BrandMark variant="full" size="lg" />);

    const logo = screen.getByRole('img', { name: 'Nallam Hospital' });
    expect(logo).toHaveClass('brand-lockup', 'brand-lg');
    expect(logo).toHaveAttribute('src', expect.stringContaining('nallam-logo'));
  });
});
