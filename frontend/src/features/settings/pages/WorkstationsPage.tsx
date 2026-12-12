import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Monitor } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { formatDate } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Badge } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { Card } from '@/shared/ui/Card';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { EmptyState } from '@/shared/ui/EmptyState';
import { Field } from '@/shared/ui/Field';
import { Input } from '@/shared/ui/Input';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { Switch } from '@/shared/ui/Switch';
import {
  fetchWorkstations,
  registerWorkstation,
  revokeWorkstation,
  setWorkstationLock,
  WORKSTATIONS_KEY,
  type Workstation,
  type WorkstationOverview,
} from '../api';
import { SettingsTabs } from '../components/SettingsTabs';
import { messageOf } from '../errors';

const SUBTITLE =
  'Counter computers each role may sign in at. Register a computer while sitting at it.';

/** Settings → Workstations (01-platform §4.5, P-9). */
export function WorkstationsPage() {
  const query = useQuery({
    queryKey: WORKSTATIONS_KEY,
    queryFn: ({ signal }) => fetchWorkstations(signal),
  });
  return (
    <>
      <PageHeader subtitle={SUBTITLE} />
      <SettingsTabs />
      {query.data ? (
        <WorkstationsCard overview={query.data} />
      ) : query.isError ? (
        <Alert tone="danger">{messageOf(query.error)}</Alert>
      ) : (
        <Spinner dark />
      )}
    </>
  );
}

function WorkstationsCard({ overview }: { overview: WorkstationOverview }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [revoking, setRevoking] = useState<Workstation | null>(null);
  const refresh = () => queryClient.invalidateQueries({ queryKey: WORKSTATIONS_KEY });

  const lock = useMutation({
    mutationFn: (on: boolean) => setWorkstationLock(on, overview.enforceVersion),
    onSuccess: (next) => {
      queryClient.setQueryData(WORKSTATIONS_KEY, next);
      toast(next.enforce ? 'Workstation lock is on.' : 'Workstation lock is off.', 'success');
    },
    onError: () => void refresh(),
  });
  const revoke = useMutation({
    mutationFn: (w: Workstation) => revokeWorkstation(w.id),
    onSuccess: () => {
      setRevoking(null);
      toast('Workstation revoked.', 'success');
      void refresh();
    },
  });
  const failure = lock.error ?? revoke.error;

  return (
    <div className="grid grid-2">
      <Card title="Registered workstations">
        <Switch
          className="switch-desc mb-2"
          checked={overview.enforce}
          disabled={lock.isPending}
          onChange={(on) => {
            lock.mutate(on);
          }}
        >
          <span>
            <strong>Workstation lock</strong>
            <small>
              A role that has workstations can sign in only at them. Roles with none are not
              restricted, and the owner is never locked out.
            </small>
          </span>
        </Switch>
        {failure ? <Alert tone="danger">{messageOf(failure)}</Alert> : null}
        {overview.list.length ? (
          <div className="table-scroll">
            <table className="table dense">
              <thead>
                <tr>
                  <th>Code</th>
                  <th>Name</th>
                  <th>Roles</th>
                  <th>Added</th>
                  <th>Status</th>
                  <th>
                    <span className="sr-only">Actions</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {overview.list.map((w) => (
                  <tr key={w.id}>
                    <td className="mono">{w.code}</td>
                    <td>
                      <span className="cell-main">{w.name}</span>
                      <span className="cell-sub">
                        {w.location ?? ''}
                        {w.thisComputer ? ' · this computer' : ''}
                      </span>
                    </td>
                    <td>{w.roleNames.join(', ')}</td>
                    <td>{formatDate(w.addedAt)}</td>
                    <td>
                      {w.active ? (
                        <Badge tone="success">Active</Badge>
                      ) : (
                        <Badge tone="neutral">Revoked</Badge>
                      )}
                    </td>
                    <td className="num">
                      {w.active ? (
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => {
                            setRevoking(w);
                          }}
                        >
                          Revoke
                        </Button>
                      ) : null}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState icon={Monitor} title="No workstations yet">
            Register the counter computers from each counter.
          </EmptyState>
        )}
      </Card>
      <RegisterCard overview={overview} />
      {revoking ? (
        <ConfirmDialog
          title={`Revoke ${revoking.code}?`}
          message={`${revoking.name} will no longer be recognised. To use it again, register it afresh.`}
          confirmLabel="Revoke"
          tone="danger"
          busy={revoke.isPending}
          onConfirm={() => {
            revoke.mutate(revoking);
          }}
          onCancel={() => {
            setRevoking(null);
          }}
        />
      ) : null}
    </div>
  );
}

function RegisterCard({ overview }: { overview: WorkstationOverview }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [name, setName] = useState('');
  const [location, setLocation] = useState('');
  const [roleIds, setRoleIds] = useState<number[]>([]);
  const register = useMutation({
    mutationFn: registerWorkstation,
    onSuccess: (made) => {
      toast(`This computer is now ${made.code}.`, 'success');
      setName('');
      setLocation('');
      setRoleIds([]);
      void queryClient.invalidateQueries({ queryKey: WORKSTATIONS_KEY });
    },
  });
  const ready = name.trim().length > 0 && roleIds.length > 0;

  return (
    <Card title="Register this computer">
      {overview.thisComputerRegistered ? (
        <Alert tone="info">This computer is already registered.</Alert>
      ) : (
        <form
          className="form-grid"
          onSubmit={(e) => {
            e.preventDefault();
            if (ready) register.mutate({ name: name.trim(), location: location.trim(), roleIds });
          }}
        >
          <Field className="col-6" label="Name" htmlFor="ws-name">
            <Input
              id="ws-name"
              maxLength={100}
              placeholder="e.g. Pharmacy counter 1"
              value={name}
              onChange={(e) => {
                setName(e.target.value);
              }}
            />
          </Field>
          <Field className="col-6" label="Location" htmlFor="ws-location">
            <Input
              id="ws-location"
              maxLength={100}
              placeholder="e.g. Ground floor"
              value={location}
              onChange={(e) => {
                setLocation(e.target.value);
              }}
            />
          </Field>
          <fieldset className="col-12 ws-roles">
            <legend>Roles that work here</legend>
            {overview.roles.map((r) => (
              <label className="check small" key={r.id}>
                <input
                  type="checkbox"
                  checked={roleIds.includes(r.id)}
                  onChange={(e) => {
                    setRoleIds(
                      e.target.checked ? [...roleIds, r.id] : roleIds.filter((x) => x !== r.id),
                    );
                  }}
                />{' '}
                {r.name}
              </label>
            ))}
          </fieldset>
          {register.isError ? (
            <div className="col-12">
              <Alert tone="danger">{messageOf(register.error)}</Alert>
            </div>
          ) : null}
          <div className="col-12">
            <Button variant="primary" type="submit" disabled={!ready} busy={register.isPending}>
              <Monitor aria-hidden="true" />
              Register this computer
            </Button>
          </div>
        </form>
      )}
    </Card>
  );
}
