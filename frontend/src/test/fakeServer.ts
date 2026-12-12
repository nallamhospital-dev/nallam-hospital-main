/** A tiny fetch stand-in: answers by method and path, records what was sent. */
export interface Call {
  method: string;
  path: string;
  body: unknown;
  headers: Headers;
}

type Reply =
  { status: number; body?: unknown } | ((call: Call) => { status: number; body?: unknown });

export function fakeServer(routes: Record<string, Reply | Reply[]>) {
  const calls: Call[] = [];
  const queues = new Map(
    Object.entries(routes).map(([k, v]) => [k, Array.isArray(v) ? [...v] : [v]] as const),
  );
  vi.spyOn(globalThis, 'fetch').mockImplementation((input, init) => {
    const path =
      typeof input === 'string' ? input : input instanceof URL ? input.pathname : input.url;
    const method = init?.method ?? 'GET';
    const body: unknown = typeof init?.body === 'string' ? JSON.parse(init.body) : undefined;
    const call: Call = { method, path, body, headers: new Headers(init?.headers) };
    calls.push(call);
    const queue = queues.get(`${method} ${path}`);
    const next = queue && queue.length > 1 ? queue.shift() : queue?.[0];
    const reply = typeof next === 'function' ? next(call) : (next ?? { status: 404 });
    const text = reply.body === undefined ? null : JSON.stringify(reply.body);
    return Promise.resolve(
      new Response(reply.status === 204 ? null : text, {
        status: reply.status,
        headers: { 'Content-Type': 'application/json' },
      }),
    );
  });
  return calls;
}

export function apiError(status: number, code: string, message: string) {
  return { status, body: { status, code, message, fieldErrors: [], traceId: '0123456789abcdef' } };
}
