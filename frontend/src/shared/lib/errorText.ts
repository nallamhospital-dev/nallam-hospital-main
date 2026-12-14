import { ApiRequestError } from '@/shared/api/http';

/** The server's own message when it gave one, else a plain fallback. */
export function errorText(error: unknown, fallback: string): string {
  return error instanceof ApiRequestError || error instanceof Error ? error.message : fallback;
}
