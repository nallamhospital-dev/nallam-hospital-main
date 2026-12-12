import { fakeServer } from '@/test/fakeServer';
import { fetchCsrfCookie } from './auth';

describe('fetchCsrfCookie', () => {
  it('resolves to null, a value a query may hold', async () => {
    fakeServer({ 'GET /api/v1/auth/csrf': { status: 204 } });
    await expect(fetchCsrfCookie()).resolves.toBeNull();
  });
});
