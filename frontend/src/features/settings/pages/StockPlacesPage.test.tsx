import { screen } from '@testing-library/react';
import { fakeServer } from '@/test/fakeServer';
import { aUser } from '@/test/fixtures';
import { renderRoutes } from '@/test/renderApp';
import { StockPlacesPage } from './StockPlacesPage';

describe('StockPlacesPage', () => {
  it('lists the fixed stock places', async () => {
    fakeServer({
      'GET /api/v1/auth/me': { status: 200, body: aUser({ permissions: ['settings.manage'] }) },
      'GET /api/v1/masters/stock-locations': {
        status: 200,
        body: [
          {
            id: 1,
            code: 'CENTRAL_STORE',
            name: 'Central Store',
            type: 'STORE',
            note: 'The only door for supplier stock',
          },
        ],
      },
    });
    renderRoutes(
      [{ path: '/settings/stock-places', element: <StockPlacesPage /> }],
      '/settings/stock-places',
    );
    expect(await screen.findByText('Central Store')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Stock places/ })).toBeInTheDocument();
  });
});
