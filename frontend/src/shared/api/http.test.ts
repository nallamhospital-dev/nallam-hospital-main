import type { MockInstance } from 'vitest';
import { ApiRequestError, apiFetch } from './http';

function jsonResponse(status: number, body: unknown, headers: Record<string, string> = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...headers },
  });
}

function lastRequest(spy: MockInstance<typeof fetch>): { init: RequestInit } {
  const call = spy.mock.calls.at(-1);
  if (!call?.[1]) {
    throw new Error('fetch was not called with options');
  }
  return { init: call[1] };
}

describe('apiFetch', () => {
  beforeEach(() => {
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
  });

  it('sends the session cookie (same origin) and never an Authorization header', async () => {
    const spy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(200, { ok: true }));

    await apiFetch('/api/v1/auth/me');

    const { init } = lastRequest(spy);
    expect(init.credentials).toBe('same-origin');
    expect(new Headers(init.headers).has('Authorization')).toBe(false);
  });

  it('echoes the CSRF cookie on a POST', async () => {
    document.cookie = 'XSRF-TOKEN=abc%20123';
    const spy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(200, {}));

    await apiFetch('/api/v1/things', { method: 'POST', body: { a: 1 } });

    const { init } = lastRequest(spy);
    const headers = new Headers(init.headers);
    expect(headers.get('X-XSRF-TOKEN')).toBe('abc 123');
    expect(headers.get('Content-Type')).toBe('application/json');
    expect(init.body).toBe('{"a":1}');
  });

  it('does not send the CSRF header on a GET', async () => {
    document.cookie = 'XSRF-TOKEN=abc';
    const spy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(200, {}));

    await apiFetch('/api/v1/things');

    expect(new Headers(lastRequest(spy).init.headers).has('X-XSRF-TOKEN')).toBe(false);
  });

  it('turns the standard error body into an ApiRequestError', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      jsonResponse(422, {
        status: 422,
        code: 'DISCOUNT_ABOVE_LIMIT',
        message: 'Discount above 10% needs the Owner’s approval.',
        fieldErrors: [],
        traceId: '8f2c1a9e7b3d4c10',
        timestamp: '2026-12-06T10:15:00+05:30',
      }),
    );

    const error = await apiFetch('/api/v1/x').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiRequestError);
    expect(error).toMatchObject({
      status: 422,
      code: 'DISCOUNT_ABOVE_LIMIT',
      traceId: '8f2c1a9e7b3d4c10',
    });
  });

  it('keeps the trace id when the error is not our JSON', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response('<html>Bad gateway</html>', {
        status: 502,
        headers: { 'X-Trace-Id': 'abcdef0123456789' },
      }),
    );

    const error = await apiFetch('/api/v1/x').catch((e: unknown) => e);

    expect(error).toMatchObject({
      status: 502,
      code: 'INTERNAL_ERROR',
      traceId: 'abcdef0123456789',
    });
  });

  it('returns undefined for 204 No Content', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(null, { status: 204 }));

    await expect(apiFetch('/api/v1/auth/logout', { method: 'POST' })).resolves.toBeUndefined();
  });
});
