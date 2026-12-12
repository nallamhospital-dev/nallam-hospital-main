/*
  The only way the app talks to the server (docs/ai/04, 07, 08).
  - Authentication is the HttpOnly session cookie the browser sends by itself; no token ever lives
    in JavaScript (D-022).
  - Every state-changing request echoes the CSRF cookie in a header (cookie-to-header pattern).
  - Every failure becomes an ApiRequestError carrying the server's code, message and trace id.
*/

export interface FieldError {
  field: string;
  message: string;
}

interface ApiErrorBody {
  status: number;
  code: string;
  message: string;
  fieldErrors: FieldError[];
  traceId: string;
}

export class ApiRequestError extends Error {
  readonly status: number;
  readonly code: string;
  readonly fieldErrors: FieldError[];
  readonly traceId: string;

  constructor(body: ApiErrorBody) {
    super(body.message);
    this.name = 'ApiRequestError';
    this.status = body.status;
    this.code = body.code;
    this.fieldErrors = body.fieldErrors;
    this.traceId = body.traceId;
  }
}

const CSRF_COOKIE = 'XSRF-TOKEN';
const CSRF_HEADER = 'X-XSRF-TOKEN';
const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS']);

type Method = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';

export interface RequestOptions {
  method?: Method;
  body?: unknown;
  headers?: Record<string, string>;
  signal?: AbortSignal;
}

export async function apiFetch<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const method = options.method ?? 'GET';
  const headers = new Headers({ Accept: 'application/json', ...options.headers });
  if (options.body !== undefined) {
    headers.set('Content-Type', 'application/json');
  }
  if (!SAFE_METHODS.has(method)) {
    const token = readCookie(CSRF_COOKIE);
    if (token) {
      headers.set(CSRF_HEADER, token);
    }
  }

  const init: RequestInit = {
    method,
    headers,
    credentials: 'same-origin',
    cache: 'no-store',
    redirect: 'error',
  };
  if (options.body !== undefined) {
    init.body = JSON.stringify(options.body);
  }
  if (options.signal) {
    init.signal = options.signal;
  }

  const response = await fetch(path, init);
  if (!response.ok) {
    throw await toApiError(response);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

/** Sends one file as multipart "file"; the browser sets the boundary, the server checks the bytes. */
export async function apiUpload<T>(path: string, file: File): Promise<T> {
  const body = new FormData();
  body.append('file', file);
  const headers = new Headers({ Accept: 'application/json' });
  const token = readCookie(CSRF_COOKIE);
  if (token) {
    headers.set(CSRF_HEADER, token);
  }
  const response = await fetch(path, {
    method: 'POST',
    headers,
    body,
    credentials: 'same-origin',
    cache: 'no-store',
    redirect: 'error',
  });
  if (!response.ok) {
    throw await toApiError(response);
  }
  return (await response.json()) as T;
}

async function toApiError(response: Response): Promise<ApiRequestError> {
  const traceId = response.headers.get('X-Trace-Id') ?? 'none';
  try {
    const body: unknown = await response.json();
    if (isApiErrorBody(body)) {
      return new ApiRequestError(body);
    }
  } catch {
    // Not our JSON (proxy page, network cut): fall through to a plain error with the trace id.
  }
  return new ApiRequestError({
    status: response.status,
    code: response.status >= 500 ? 'INTERNAL_ERROR' : 'UNEXPECTED_RESPONSE',
    message: 'The server could not be reached properly. Please try again.',
    fieldErrors: [],
    traceId,
  });
}

function isApiErrorBody(value: unknown): value is ApiErrorBody {
  if (typeof value !== 'object' || value === null) {
    return false;
  }
  const v = value as Record<string, unknown>;
  return (
    typeof v['status'] === 'number' &&
    typeof v['code'] === 'string' &&
    typeof v['message'] === 'string' &&
    typeof v['traceId'] === 'string' &&
    Array.isArray(v['fieldErrors'])
  );
}

function readCookie(name: string): string | undefined {
  const prefix = `${name}=`;
  const match = document.cookie.split('; ').find((part) => part.startsWith(prefix));
  return match ? decodeURIComponent(match.slice(prefix.length)) : undefined;
}
