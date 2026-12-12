import { ApiRequestError } from '@/shared/api/http';

/** The server's own words for a refused upload or change; a plain line when it cannot be reached. */
export function messageOf(error: unknown): string {
  return error instanceof ApiRequestError
    ? error.message
    : 'The server could not be reached. Check the network and try again.';
}
