import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Button } from './Button';

it('counts a double click on a saving button once', async () => {
  const save = vi.fn();
  const next = vi.fn();
  render(
    <>
      <Button busy={false} onClick={save}>
        Save
      </Button>
      <Button onClick={next}>Next</Button>
    </>,
  );
  await userEvent.dblClick(screen.getByRole('button', { name: 'Save' }));
  await userEvent.dblClick(screen.getByRole('button', { name: 'Next' }));
  expect(save).toHaveBeenCalledTimes(1);
  expect(next).toHaveBeenCalledTimes(2);
});
