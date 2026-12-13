import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Save } from 'lucide-react';
import { useState } from 'react';
import { ApiRequestError } from '@/shared/api/http';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Card } from '@/shared/ui/Card';
import { Field } from '@/shared/ui/Field';
import { Spinner } from '@/shared/ui/Spinner';
import {
  fetchSessionLimit,
  saveSessionLimit,
  SESSION_LIMIT_CHOICES,
  SESSION_LIMIT_KEY,
  SIGN_IN_RULES_KEY,
} from '../api';

function messageOf(error: unknown): string {
  return error instanceof ApiRequestError
    ? error.message
    : 'The server could not be reached. Check the network and try again.';
}

/** How many browsers one user may stay signed in on at the same time (D-046). */
export function SessionLimitCard() {
  const state = useQuery({
    queryKey: SESSION_LIMIT_KEY,
    queryFn: ({ signal }) => fetchSessionLimit(signal),
  });
  const queryClient = useQueryClient();
  const toast = useToast();
  const [chosen, setChosen] = useState<number>();
  const save = useMutation({
    mutationFn: (args: { value: number; version: number }) =>
      saveSessionLimit(args.value, args.version),
    onSuccess: (saved) => {
      queryClient.setQueryData(SESSION_LIMIT_KEY, saved);
      void queryClient.invalidateQueries({ queryKey: SIGN_IN_RULES_KEY });
      setChosen(undefined);
      toast('Saved. The new number applies at each user’s next sign-in.', 'success');
    },
  });

  return (
    <Card title="Sign-ins at the same time" className="mt-2">
      {state.isPending ? (
        <p className="muted">
          <Spinner dark /> Loading…
        </p>
      ) : state.isError ? (
        <Alert tone="danger">{messageOf(state.error)}</Alert>
      ) : (
        <form
          noValidate
          onSubmit={(e) => {
            e.preventDefault();
            const value = chosen ?? state.data.maxSessionsPerUser;
            if (value === state.data.maxSessionsPerUser) {
              toast('Nothing has changed.', 'info');
              return;
            }
            save.mutate({ value, version: state.data.version });
          }}
        >
          <p className="muted">
            How many computers or phones one person may stay signed in on. When someone signs in
            once more beyond this number, their oldest sign-in is ended.
          </p>
          {save.isError ? <Alert tone="danger">{messageOf(save.error)}</Alert> : null}
          <Field label="Sign-ins allowed per user at the same time" htmlFor="sec-sessions">
            <select
              id="sec-sessions"
              className="input"
              value={String(chosen ?? state.data.maxSessionsPerUser)}
              onChange={(e) => {
                setChosen(Number(e.target.value));
              }}
            >
              {SESSION_LIMIT_CHOICES.map((n) => (
                <option key={n} value={String(n)}>
                  {n === 1 ? '1 (a new sign-in ends the old one)' : String(n)}
                </option>
              ))}
            </select>
          </Field>
          <Button variant="primary" type="submit" busy={save.isPending} busyLabel="Saving…">
            <Save aria-hidden="true" />
            Save
          </Button>
        </form>
      )}
    </Card>
  );
}
