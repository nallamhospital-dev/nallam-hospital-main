import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Copy, Lock, Pencil, Plus, Power, PowerOff, ShieldCheck } from 'lucide-react';
import { useState } from 'react';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Badge, Tag } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { Card } from '@/shared/ui/Card';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { fetchRoles, ROLES_KEY, setRoleActive, type Role } from '../api';
import { RoleFormModal } from '../components/RoleFormModal';
import { messageOf } from '../errors';
import { UserAccountsTabs } from './UserAccountsTabs';
import '../users.css';

type Dialog =
  { kind: 'form'; mode: 'add' | 'edit' | 'copy'; role?: Role } | { kind: 'switch'; role: Role };

/** Roles and responsibilities (01-platform §19, D-027): the Super Admin makes and edits roles. */
export function RolesPage() {
  const roles = useQuery({ queryKey: ROLES_KEY, queryFn: ({ signal }) => fetchRoles(signal) });
  const [dialog, setDialog] = useState<Dialog | null>(null);
  const close = () => {
    setDialog(null);
  };

  return (
    <>
      <PageHeader
        subtitle="A role is a name and the responsibilities it holds. Give each person one role on the Users tab."
        actions={
          <Button
            variant="primary"
            onClick={() => {
              setDialog({ kind: 'form', mode: 'add' });
            }}
          >
            <Plus aria-hidden="true" />
            Add role
          </Button>
        }
      />
      <UserAccountsTabs />
      {roles.isPending ? (
        <p className="muted">
          <Spinner dark /> Loading roles…
        </p>
      ) : roles.isError ? (
        <Alert tone="danger">{messageOf(roles.error)}</Alert>
      ) : (
        <Card title="Roles" sub="Changes reach the people in a role on their next click." flush>
          <div className="table-scroll">
            <table className="table">
              <thead>
                <tr>
                  <th>Role</th>
                  <th className="ta-right">Responsibilities</th>
                  <th className="ta-right">Active users</th>
                  <th>Two-step</th>
                  <th>Status</th>
                  <th>
                    <span className="sr-only">Actions</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {roles.data.map((r) => (
                  <tr key={r.id} className={r.active ? undefined : 'row-muted'}>
                    <td>
                      <div className="cell-main">
                        {r.name}
                        {r.locked ? (
                          <>
                            {' '}
                            <Tag tone="info">Locked</Tag>
                          </>
                        ) : null}
                      </div>
                      <div className="cell-sub">{r.description}</div>
                    </td>
                    <td className="ta-right num">{r.responsibilities.length}</td>
                    <td className="ta-right num">{r.activeUsers}</td>
                    <td>
                      {r.needsTwoStep ? (
                        <Badge tone="info">Needed</Badge>
                      ) : (
                        <span className="muted">—</span>
                      )}
                    </td>
                    <td>
                      {r.active ? (
                        <Badge tone="success">Active</Badge>
                      ) : (
                        <Badge tone="muted">Switched off</Badge>
                      )}
                    </td>
                    <td>
                      <div className="row-actions">
                        {r.locked ? (
                          <span
                            className="muted small"
                            title="The Super Admin role always holds every responsibility."
                          >
                            <Lock className="ic-inline" aria-hidden="true" /> Fixed
                          </span>
                        ) : (
                          <>
                            <RowButton
                              label="Edit"
                              role={r}
                              icon={Pencil}
                              onClick={() => {
                                setDialog({ kind: 'form', mode: 'edit', role: r });
                              }}
                            />
                            <RowButton
                              label="Copy"
                              role={r}
                              icon={Copy}
                              onClick={() => {
                                setDialog({ kind: 'form', mode: 'copy', role: r });
                              }}
                            />
                            <RowButton
                              label={r.active ? 'Switch off' : 'Switch on'}
                              role={r}
                              icon={r.active ? PowerOff : Power}
                              onClick={() => {
                                setDialog({ kind: 'switch', role: r });
                              }}
                            />
                          </>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Card>
      )}
      {dialog?.kind === 'form' ? (
        <RoleFormModal
          mode={dialog.mode}
          {...(dialog.role ? { role: dialog.role } : {})}
          onClose={close}
        />
      ) : null}
      {dialog?.kind === 'switch' ? <SwitchRole role={dialog.role} onClose={close} /> : null}
    </>
  );
}

function RowButton({
  label,
  role,
  icon: Icon,
  onClick,
}: {
  label: string;
  role: Role;
  icon: typeof ShieldCheck;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      className="btn btn-ghost btn-sm"
      title={label}
      aria-label={`${label}: ${role.name}`}
      onClick={onClick}
    >
      <Icon aria-hidden="true" />
    </button>
  );
}

function SwitchRole({ role, onClose }: { role: Role; onClose: () => void }) {
  const on = !role.active;
  const queryClient = useQueryClient();
  const toast = useToast();
  const [error, setError] = useState<string>();
  const run = useMutation({
    mutationFn: () => setRoleActive(role, on),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ROLES_KEY });
      toast(on ? `${role.name} is switched on.` : `${role.name} is switched off.`);
      onClose();
    },
    onError: (e) => {
      setError(messageOf(e));
    },
  });
  return (
    <ConfirmDialog
      title={on ? `Switch on ${role.name}?` : `Switch off ${role.name}?`}
      message={
        on
          ? 'The role can be given to people again.'
          : 'The role can no longer be given to anyone. It stays in the history and can be switched on again.'
      }
      confirmLabel={on ? 'Switch on' : 'Switch off'}
      tone={on ? 'primary' : 'danger'}
      icon={on ? Power : PowerOff}
      busy={run.isPending}
      error={error}
      onConfirm={() => {
        run.mutate();
      }}
      onCancel={onClose}
    />
  );
}
