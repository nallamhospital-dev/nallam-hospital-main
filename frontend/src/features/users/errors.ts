import { ApiRequestError } from '@/shared/api/http';

export function messageOf(error: unknown): string {
  return error instanceof ApiRequestError
    ? error.message
    : 'The server could not be reached. Check the network and try again.';
}
