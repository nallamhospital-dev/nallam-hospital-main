import { useMatches } from 'react-router';

/** What a route tells the shell: the top-bar title and the browser tab title. */
export interface RouteMeta {
  title: string;
}

function isRouteMeta(handle: unknown): handle is RouteMeta {
  return typeof handle === 'object' && handle !== null && 'title' in handle;
}

/** The deepest matched route's title. */
export function usePageTitle(): string {
  const matches = useMatches();
  for (let i = matches.length - 1; i >= 0; i--) {
    const handle = matches[i]?.handle;
    if (isRouteMeta(handle)) return handle.title;
  }
  return '';
}
