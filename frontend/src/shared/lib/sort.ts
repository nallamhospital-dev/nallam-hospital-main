export interface SortState {
  key: string;
  dir: 'asc' | 'desc';
}

/** The demo's click rule (components.js): a new column starts ascending, the same column flips. */
export function nextSort(current: SortState, key: string): SortState {
  return { key, dir: current.key === key && current.dir === 'asc' ? 'desc' : 'asc' };
}

/** The `sort` query value, or nothing when it is the server's own default order. */
export function sortParam(sort: SortState, serverDefault: SortState): string | undefined {
  return sort.key === serverDefault.key && sort.dir === serverDefault.dir
    ? undefined
    : `${sort.key},${sort.dir}`;
}
