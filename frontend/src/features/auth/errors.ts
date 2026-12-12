import { ApiRequestError } from '@/shared/api/http';

/** The server's own plain-words message, or a safe general one for anything unexpected. */
export function messageOf(error: unknown): string {
  if (error instanceof ApiRequestError) return error.message;
  return 'The server could not be reached. Check the network and try again.';
}

export function codeOf(error: unknown): string | undefined {
  return error instanceof ApiRequestError ? error.code : undefined;
}
