import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { ApiRequestError } from '@/shared/api/http';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { formatDate } from '@/shared/lib/format';
import { Alert } from '@/shared/ui/Alert';
import { Button } from '@/shared/ui/Button';
import { Card } from '@/shared/ui/Card';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { Input } from '@/shared/ui/Input';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { SettingRow } from '@/shared/ui/SettingRow';
import { Switch } from '@/shared/ui/Switch';
import {
  addNetwork,
  fetchNetworks,
  NETWORKS_KEY,
  removeNetwork,
  saveNetworkSwitches,
  setNetworkActive,
  type AllowedNetwork,
  type NetworkOverview,
} from '../api';
import { SettingsTabs } from '../components/SettingsTabs';
import { networkSchema, type NetworkForm } from '../schemas';

function messageOf(error: unknown): string {
  if (error instanceof ApiRequestError && error.status === 409 && error.code === 'STALE_VERSION')
    return 'Someone else changed this a moment ago. The page now shows their change; try again.';
  return error instanceof ApiRequestError
    ? error.message
    : 'The server could not be reached. Check the network and try again.';
}

/** Settings → Hospital Network Access (demo settings.js; P-8, K15 §1). */
export function NetworkSettingsPage() {
  const state = useQuery({
    queryKey: NETWORKS_KEY,
    queryFn: ({ signal }) => fetchNetworks(signal),
  });
  return (
    <>
      <PageHeader subtitle="Where staff may sign in from. Every change is recorded and the Owner is told." />
      <SettingsTabs />
      {state.isPending ? (
        <p className="muted">
          <Spinner dark /> Loading…
        </p>
      ) : state.isError ? (
        <Alert tone="danger">{messageOf(state.error)}</Alert>
      ) : (
        <NetworkAccess overview={state.data} />
      )}
    </>
  );
}

function NetworkAccess({ overview }: { overview: NetworkOverview }) {
  const { switches, networks, yourAddress } = overview;
  const queryClient = useQueryClient();
  const toast = useToast();
  const [removing, setRemoving] = useState<AllowedNetwork | null>(null);
  const refresh = () => queryClient.invalidateQueries({ queryKey: NETWORKS_KEY });

  const saveSwitches = useMutation({
    mutationFn: saveNetworkSwitches,
    onSettled: refresh,
    onSuccess: () => {
      toast('Network access updated.', 'success');
    },
  });
  const toggle = useMutation({
    mutationFn: ({ id, active }: { id: number; active: boolean }) => setNetworkActive(id, active),
    onSettled: refresh,
  });
  const remove = useMutation({
    mutationFn: (id: number) => removeNetwork(id),
    onSuccess: () => {
      setRemoving(null);
      toast('Connection removed.', 'success');
      return refresh();
    },
  });
  const add = useMutation({
    mutationFn: (form: NetworkForm) => addNetwork(form.label, form.address),
    onSuccess: () => {
      reset({ label: '', address: '' });
      toast('Connection added.', 'success');
      return refresh();
    },
  });
  const {
    register,
    handleSubmit,
    reset,
    setValue,
    formState: { errors },
  } = useForm<NetworkForm>({
    resolver: zodResolver(networkSchema),
    defaultValues: { label: '', address: '' },
  });

  const failure = saveSwitches.error ?? toggle.error ?? add.error;
  const noneActive = !networks.some((n) => n.active);
  const staging = useCurrentUser().data?.environment === 'STAGING';

  return (
    <Card title="Hospital Network Access">
      <p className="muted mb-2">
        Staff and managers can sign in only from the hospital&apos;s own internet connections listed
        here.{' '}
        {switches.ownerAnywhere
          ? 'The owner can sign in from anywhere.'
          : 'The owner is also restricted.'}
      </p>
      {staging ? (
        <Alert tone="info">
          Staging: these settings are kept, but sign-in does not check the network here. Production
          applies them.
        </Alert>
      ) : null}
      <div className="setting-rows">
        <SettingRow
          title="Restrict staff and managers to these addresses"
          description="Sign-in works only from the connections marked Allowed below."
          checked={switches.restrictStaff}
          disabled={saveSwitches.isPending}
          onChange={(on) => {
            saveSwitches.mutate({ ...switches, restrictStaff: on });
          }}
        />
        <SettingRow
          title="Owner can sign in from anywhere"
          description="Lets the owner check the hospital from home or while travelling."
          checked={switches.ownerAnywhere}
          disabled={saveSwitches.isPending}
          onChange={(on) => {
            saveSwitches.mutate({ ...switches, ownerAnywhere: on });
          }}
        />
      </div>
      {switches.restrictStaff ? null : (
        <Alert tone="warning">
          The network lock is off: staff can sign in from any internet connection.
        </Alert>
      )}
      {failure ? <Alert tone="danger">{messageOf(failure)}</Alert> : null}
      <div className="table-scroll">
        <table className="table dense">
          <thead>
            <tr>
              <th>Connection</th>
              <th>IP address / range</th>
              <th>Added</th>
              <th>Status</th>
              <th>
                <span className="sr-only">Remove</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {networks.length === 0 ? (
              <tr>
                <td colSpan={5} className="muted">
                  No connections added — staff cannot sign in until one is added.
                </td>
              </tr>
            ) : (
              networks.map((n) => (
                <tr key={n.id}>
                  <td className="cell-main">{n.label}</td>
                  <td className="mono">{n.cidr}</td>
                  <td className="cell-sub">{formatDate(n.addedAt)}</td>
                  <td>
                    <Switch
                      className="small"
                      checked={n.active}
                      disabled={toggle.isPending}
                      onChange={(active) => {
                        toggle.mutate({ id: n.id, active });
                      }}
                    >
                      {n.active ? 'Allowed' : 'Blocked'}
                      <span className="sr-only"> {n.label}</span>
                    </Switch>
                  </td>
                  <td className="ta-right">
                    <Button
                      variant="ghost"
                      size="sm"
                      className="text-danger"
                      title="Remove"
                      aria-label={`Remove ${n.label}`}
                      onClick={() => {
                        remove.reset();
                        setRemoving(n);
                      }}
                    >
                      <Trash2 aria-hidden="true" />
                    </Button>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
      {switches.restrictStaff && noneActive && networks.length > 0 ? (
        <Alert tone="warning">Every connection is blocked: staff cannot sign in.</Alert>
      ) : null}
      <form
        className="row mt-2 net-add"
        noValidate
        onSubmit={(e) =>
          void handleSubmit((form) => {
            add.mutate(form);
          })(e)
        }
      >
        <Input
          className="net-add-label"
          aria-label="Connection name"
          placeholder="Name, e.g. Ground floor reception broadband"
          invalid={Boolean(errors.label)}
          {...register('label')}
        />
        <Input
          className="mono net-add-address"
          aria-label="IP address or range"
          placeholder="IP, e.g. 117.193.52.40 or 49.204.118.0/24"
          invalid={Boolean(errors.address)}
          {...register('address')}
        />
        <Button type="submit" busy={add.isPending}>
          <Plus aria-hidden="true" />
          Add
        </Button>
      </form>
      {errors.label || errors.address ? (
        <p className="field-error" role="alert">
          {errors.label?.message ?? errors.address?.message}
        </p>
      ) : null}
      <p className="field-hint mt-1">
        Ask your internet provider for the hospital&apos;s static IP address. Use a range (…/24) for
        routers that change address. This computer is connecting from{' '}
        <span className="mono">{yourAddress}</span>{' '}
        <Button
          variant="ghost"
          size="sm"
          onClick={() => {
            setValue('address', yourAddress, { shouldValidate: true });
          }}
        >
          Use this address
        </Button>
      </p>
      {removing ? (
        <ConfirmDialog
          title="Remove this connection?"
          tone="danger"
          icon={Trash2}
          confirmLabel="Remove"
          message={
            <>
              Staff using <strong>{removing.label}</strong> ({removing.cidr}) will not be able to
              sign in. To stop it for a while instead, switch it to Blocked.
            </>
          }
          busy={remove.isPending}
          error={remove.isError ? messageOf(remove.error) : undefined}
          onConfirm={() => {
            remove.mutate(removing.id);
          }}
          onCancel={() => {
            setRemoving(null);
          }}
        />
      ) : null}
    </Card>
  );
}
