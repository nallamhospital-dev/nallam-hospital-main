import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { nextSort, sortParam, type SortState } from '@/shared/lib/sort';
import { SortableTh } from './SortableTh';

function header(sort: SortState, onSort = vi.fn()) {
  render(
    <table>
      <thead>
        <tr>
          <SortableTh label="Name" sortKey="name" sort={sort} onSort={onSort} />
        </tr>
      </thead>
    </table>,
  );
  return { th: screen.getByRole('columnheader', { name: /Name/ }), onSort };
}

describe('SortableTh', () => {
  it('starts a new column ascending and flips the same column', () => {
    expect(nextSort({ key: 'registered', dir: 'desc' }, 'name')).toEqual({
      key: 'name',
      dir: 'asc',
    });
    expect(nextSort({ key: 'name', dir: 'asc' }, 'name')).toEqual({ key: 'name', dir: 'desc' });
    expect(nextSort({ key: 'name', dir: 'desc' }, 'name')).toEqual({ key: 'name', dir: 'asc' });
  });

  it('sends no sort for the server default order', () => {
    const byDate: SortState = { key: 'registered', dir: 'desc' };
    expect(sortParam(byDate, byDate)).toBeUndefined();
    expect(sortParam({ key: 'name', dir: 'asc' }, byDate)).toBe('name,asc');
  });

  it('shows the demo mark and tells screen readers the order', () => {
    const idle = header({ key: 'registered', dir: 'desc' });
    expect(idle.th).toHaveClass('sortable');
    expect(idle.th).not.toHaveClass('sorted');
    expect(idle.th).toHaveAttribute('aria-sort', 'none');
    expect(idle.th).toHaveTextContent('Name↕');
  });

  it('marks the sorted column and sorts by click or keyboard', async () => {
    const { th, onSort } = header({ key: 'name', dir: 'asc' });
    expect(th).toHaveClass('sortable', 'sorted');
    expect(th).toHaveAttribute('aria-sort', 'ascending');
    expect(th).toHaveTextContent('Name▲');

    const user = userEvent.setup();
    await user.click(th);
    expect(onSort).toHaveBeenLastCalledWith({ key: 'name', dir: 'desc' });
    th.focus();
    await user.keyboard('{Enter}');
    expect(onSort).toHaveBeenCalledTimes(2);
  });
});
