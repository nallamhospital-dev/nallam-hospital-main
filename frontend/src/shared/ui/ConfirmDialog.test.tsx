import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ConfirmDialog } from './ConfirmDialog';

describe('ConfirmDialog', () => {
  it('will not confirm a dangerous action without a reason', async () => {
    const onConfirm = vi.fn();
    render(
      <ConfirmDialog
        title="Cancel bill?"
        message="The bill is cancelled and the stock goes back."
        confirmLabel="Cancel bill"
        tone="danger"
        reasonLabel="Reason"
        onConfirm={onConfirm}
        onCancel={vi.fn()}
      />,
    );

    await userEvent.click(screen.getByRole('button', { name: 'Cancel bill' }));
    expect(screen.getByText('Please provide a reason.')).toBeInTheDocument();
    expect(onConfirm).not.toHaveBeenCalled();

    await userEvent.type(screen.getByLabelText(/Reason/), '  Wrong patient  ');
    await userEvent.click(screen.getByRole('button', { name: 'Cancel bill' }));
    expect(onConfirm).toHaveBeenCalledWith('Wrong patient');
  });

  it('closes with Esc without confirming', async () => {
    const onCancel = vi.fn();
    const onConfirm = vi.fn();
    render(
      <ConfirmDialog title="Sign out?" message="…" onConfirm={onConfirm} onCancel={onCancel} />,
    );

    await userEvent.keyboard('{Escape}');
    expect(onCancel).toHaveBeenCalled();
    expect(onConfirm).not.toHaveBeenCalled();
  });
});
