import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Check,
  KeyRound,
  LockOpen,
  LogOut,
  Pencil,
  SmartphoneNfc,
  UserCheck,
  UserPlus,
  UserX,
  type LucideIcon,
} from 'lucide-react';
import { useState } from 'react';
import { avatarTone } from '@/shared/lib/avatarTone';
import { formatDateTime } from '@/shared/lib/format';
import { initials } from '@/shared/lib/initials';
import { useCurrentUser } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';
import { Alert } from '@/shared/ui/Alert';
import { Badge, Tag } from '@/shared/ui/Badge';
import { Button } from '@/shared/ui/Button';
import { Card } from '@/shared/ui/Card';
import { ConfirmDialog } from '@/shared/ui/ConfirmDialog';
import { PageHeader } from '@/shared/ui/PageHeader';
import { Spinner } from '@/shared/ui/Spinner';
import { ZoneCard } from '@/shared/ui/ZoneCard';
import { ACCESS_MATRIX } from '../accessMatrix';
import {
  fetchRoles,
  fetchUsers,
  ROLES_KEY,
  USERS_KEY,
  userAction,
  type Role,
  type UserAccount,
  type UserAction,
} from '../api';
import { ResetPasswordModal } from '../components/ResetPasswordModal';
import { UserFormModal } from '../components/UserFormModal';
import { messageOf } from '../errors';
import { UserAccountsTabs } from './UserAccountsTabs';
import '../users.css';

type Dialog =
  | { kind: 'form'; user?: UserAccount }
  | { kind: 'password'; user: UserAccount }
  | { kind: 'action'; user: UserAccount; action: UserAction };

interface ActionText {
  title: (u: UserAccount) => string;
  message: string;
  confirm: string;
  done: (u: UserAccount) => string;
  tone: 'primary' | 'danger';
  icon: LucideIcon;
}

const ACTIONS: Record<UserAction, ActionText> = {
  disable: {
    title: (u) => `Deactivate ${u.fullName}?`,
    message: 'They will not be able to sign in. Their past bills and records stay unchanged.',
    confirm: 'Deactivate',
    done: (u) => `${u.fullName} deactivated.`,
    tone: 'danger',
    icon: UserX,
  },
  enable: {
    title: (u) => `Activate ${u.fullName}?`,
    message: 'They will be able to sign in again.',
    confirm: 'Activate',
    done: (u) => `${u.fullName} activated.`,
    tone: 'primary',
    icon: UserCheck,
  },
  unlock: {
    title: (u) => `Unlock ${u.fullName}?`,
    message: 'The account was locked after repeated wrong passwords. They can try again now.',
    confirm: 'Unlock',
    done: (u) => `${u.fullName} can sign in again.`,
    tone: 'primary',
    icon: LockOpen,
  },
  'two-step-reset': {
    title: (u) => `Reset two-step sign-in for ${u.fullName}?`,
    message:
      'Use this when their phone is lost or replaced. Their phone code and recovery codes stop working, and they set it up again at the next sign-in.',
    confirm: 'Reset two-step',
    done: (u) => `Two-step sign-in reset for ${u.fullName}.`,
    tone: 'danger',
    icon: SmartphoneNfc,
  },
  'end-sessions': {
    title: (u) => `Sign ${u.fullName} out everywhere?`,
    message: 'Every open session of this account ends now. They can sign in again.',
    confirm: 'Sign out everywhere',
    done: (u) => `${u.fullName} has been signed out everywhere.`,
    tone: 'danger',
    icon: LogOut,
  },
};

/** User Accounts (demo modules/users.js): overview, accounts table and the access matrix. */
export function UsersPage() {
  const me = useCurrentUser().data;
  const users = useQuery({ queryKey: USERS_KEY, queryFn: ({ signal }) => fetchUsers(signal) });
  const roles = useQuery({ queryKey: ROLES_KEY, queryFn: ({ signal }) => fetchRoles(signal) });
  const [dialog, setDialog] = useState<Dialog | null>(null);
  const close = () => {
    setDialog(null);
  };

  if (users.isPending || roles.isPending) {
    return (
      <p className="muted">
        <Spinner dark /> Loading accounts…
      </p>
    );
  }
  if (users.isError || roles.isError) {
    return <Alert tone="danger">{messageOf(users.error ?? roles.error)}</Alert>;
  }

  const { activeAccounts, maxAccounts } = users.data;
  const all = users.data.users;
  const active = all.filter((u) => u.status === 'ACTIVE');
  const full = activeAccounts >= maxAccounts;
  const rolesInUse = new Set(active.map((u) => u.roleId)).size;
  const signatories = active.filter((u) => u.signatory).length;
  const deactivated = all.length - active.length;

  return (
    <>
      <PageHeader
        subtitle="Every staff member signs in with their own account — permissions, lab signatories and audit accountability."
        actions={
          <Button
            variant="primary"
            disabled={full}
            title={full ? `The licence allows ${String(maxAccounts)} active accounts.` : undefined}
            onClick={() => {
              setDialog({ kind: 'form' });
            }}
          >
            <UserPlus aria-hidden="true" />
            Add user
          </Button>
        }
      />
      <UserAccountsTabs />
      <section className="inv-zones" aria-label="User accounts overview">
        <ZoneCard
          icon="users"
          tone={full ? 'warn' : 'teal'}
          label="Active Accounts"
          value={
            <>
              {activeAccounts} <small>/ {maxAccounts}</small>
            </>
          }
          sub="Licence capacity"
        />
        <ZoneCard
          icon="settings"
          tone="navy"
          label="Roles Active"
          value={rolesInUse}
          sub="Role access profiles"
        />
        <ZoneCard
          icon="shield"
          tone="info"
          label="Lab Signatories"
          value={signatories}
          sub="Authorised doctors"
        />
        <ZoneCard
          icon="lock"
          tone={deactivated ? 'danger' : 'ok'}
          label="Deactivated"
          value={deactivated}
          sub="Locked accounts"
        />
      </section>
      <Card title="User Accounts" flush>
        <div className="table-scroll">
          <table className="table">
            <thead>
              <tr>
                <th>Person</th>
                <th>Username</th>
                <th>Role</th>
                <th>Phone</th>
                <th>Last sign-in</th>
                <th>Status</th>
                <th>
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {all.map((u) => (
                <UserRow key={u.id} user={u} isMe={u.id === me?.id} open={setDialog} />
              ))}
            </tbody>
          </table>
        </div>
      </Card>
      <AccessMatrix roles={roles.data.filter((r) => r.active)} />
      {dialog?.kind === 'form' ? (
        <UserFormModal
          {...(dialog.user ? { user: dialog.user } : {})}
          roles={roles.data}
          inUse={activeAccounts}
          maxAccounts={maxAccounts}
          onClose={close}
        />
      ) : null}
      {dialog?.kind === 'password' ? (
        <ResetPasswordModal user={dialog.user} onClose={close} />
      ) : null}
      {dialog?.kind === 'action' ? (
        <ActionDialog user={dialog.user} action={dialog.action} onClose={close} />
      ) : null}
    </>
  );
}

function UserRow({
  user: u,
  isMe,
  open,
}: {
  user: UserAccount;
  isMe: boolean;
  open: (d: Dialog) => void;
}) {
  const active = u.status === 'ACTIVE';
  const iconButton = (label: string, Icon: LucideIcon, onClick: () => void) => (
    <button
      type="button"
      className="btn btn-ghost btn-sm"
      title={label}
      aria-label={`${label}: ${u.fullName}`}
      onClick={onClick}
    >
      <Icon aria-hidden="true" />
    </button>
  );
  const sub = [u.designation, u.signatory ? 'Lab signatory' : null, u.councilRegNo]
    .filter(Boolean)
    .join(' · ');
  return (
    <tr className={active ? undefined : 'row-muted'}>
      <td>
        <div className="row">
          <span className={`avatar ${avatarTone(u.fullName)}`}>{initials(u.fullName)}</span>
          <div>
            <div className="cell-main">
              {u.fullName}
              {isMe ? (
                <>
                  {' '}
                  <Tag tone="info">You</Tag>
                </>
              ) : null}
            </div>
            {sub ? <div className="cell-sub">{sub}</div> : null}
          </div>
        </div>
      </td>
      <td className="mono">{u.username}</td>
      <td>{u.roleName}</td>
      <td className="small">{u.phone ?? '—'}</td>
      <td className="small">
        {u.lastSignInAt ? formatDateTime(u.lastSignInAt) : 'Not signed in yet'}
      </td>
      <td>
        {!active ? (
          <Badge tone="muted">Deactivated</Badge>
        ) : u.locked ? (
          <Badge tone="warning">Locked</Badge>
        ) : (
          <Badge tone="success">Active</Badge>
        )}
      </td>
      <td>
        <div className="row-actions">
          {iconButton('Edit', Pencil, () => {
            open({ kind: 'form', user: u });
          })}
          {isMe ? null : (
            <>
              {iconButton('Reset password', KeyRound, () => {
                open({ kind: 'password', user: u });
              })}
              {u.locked
                ? iconButton('Unlock', LockOpen, () => {
                    open({ kind: 'action', user: u, action: 'unlock' });
                  })
                : null}
              {u.twoStepSetUp
                ? iconButton('Reset two-step', SmartphoneNfc, () => {
                    open({ kind: 'action', user: u, action: 'two-step-reset' });
                  })
                : null}
              {active
                ? iconButton('Sign out everywhere', LogOut, () => {
                    open({ kind: 'action', user: u, action: 'end-sessions' });
                  })
                : null}
              {iconButton(active ? 'Deactivate' : 'Activate', active ? UserX : UserCheck, () => {
                open({ kind: 'action', user: u, action: active ? 'disable' : 'enable' });
              })}
            </>
          )}
        </div>
      </td>
    </tr>
  );
}

function ActionDialog({
  user,
  action,
  onClose,
}: {
  user: UserAccount;
  action: UserAction;
  onClose: () => void;
}) {
  const text = ACTIONS[action];
  const queryClient = useQueryClient();
  const toast = useToast();
  const [error, setError] = useState<string>();
  const run = useMutation({
    mutationFn: () => userAction(user.id, action),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: USERS_KEY });
      void queryClient.invalidateQueries({ queryKey: ROLES_KEY });
      toast(text.done(user));
      onClose();
    },
    onError: (e) => {
      setError(messageOf(e));
    },
  });
  return (
    <ConfirmDialog
      title={text.title(user)}
      message={text.message}
      confirmLabel={text.confirm}
      tone={text.tone}
      icon={text.icon}
      busy={run.isPending}
      error={error}
      onConfirm={() => {
        run.mutate();
      }}
      onCancel={onClose}
    />
  );
}

function AccessMatrix({ roles }: { roles: readonly Role[] }) {
  return (
    <Card title="What each role can open" className="mt-2" flush>
      <div className="table-scroll">
        <table className="table dense access-matrix">
          <thead>
            <tr>
              <th>Screen</th>
              {roles.map((r) => (
                <th key={r.id} className="ta-center">
                  {r.name}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {ACCESS_MATRIX.map(([label, Icon, codes]) => (
              <tr key={label}>
                <td>
                  <Icon className="ic-inline" aria-hidden="true" /> {label}
                </td>
                {roles.map((r) => (
                  <td key={r.id} className="ta-center">
                    {[codes].flat().some((c) => r.responsibilities.includes(c)) ? (
                      <span className="am-yes" aria-label="Yes">
                        <Check aria-hidden="true" />
                      </span>
                    ) : (
                      <span className="am-no" aria-label="No">
                        —
                      </span>
                    )}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="muted small access-note">
        Roles are made by the Super Admin from responsibilities. A tick means the role holds the
        responsibility that opens the screen.
      </p>
    </Card>
  );
}
