import { apiFetch, apiUpload } from '@/shared/api/http';

/** Server shapes of the Roles and User Accounts screens (01-platform §4.4, §8, §19). */

export interface Responsibility {
  code: string;
  description: string;
}

export interface ResponsibilityGroup {
  name: string;
  responsibilities: Responsibility[];
}

export interface Role {
  id: number;
  code: string;
  name: string;
  description: string;
  active: boolean;
  locked: boolean;
  needsTwoStep: boolean;
  responsibilities: string[];
  activeUsers: number;
  version: number;
}

export interface RoleInput {
  name: string;
  description: string;
  needsTwoStep: boolean;
  responsibilities: string[];
  version?: number;
}

export interface UserAccount {
  id: number;
  username: string;
  fullName: string;
  phone: string | null;
  designation: string | null;
  qualification: string | null;
  councilRegNo: string | null;
  signatory: boolean;
  hasSignature: boolean;
  roleId: number;
  roleName: string;
  status: 'ACTIVE' | 'DISABLED';
  locked: boolean;
  twoStepSetUp: boolean;
  mustChangePassword: boolean;
  lastSignInAt: string | null;
  version: number;
}

export interface UsersOverview {
  users: UserAccount[];
  maxAccounts: number;
  activeAccounts: number;
}

export interface UserDetails {
  fullName: string;
  phone: string;
  roleId: number;
  designation: string;
  qualification: string;
  councilRegNo: string;
  signatory: boolean;
}

export type NewUser = UserDetails & { username: string; temporaryPassword: string };

/** R-6: only the locked Super Admin role holds these; the server refuses them on any other role. */
export const RESERVED_RESPONSIBILITIES: ReadonlySet<string> = new Set([
  'roles.manage',
  'settings.manage',
  'network.manage',
]);

export const USERS_KEY = ['users'] as const;
export const ROLES_KEY = ['roles'] as const;
export const RESPONSIBILITIES_KEY = ['responsibilities'] as const;

export const fetchUsers = (signal?: AbortSignal) =>
  apiFetch<UsersOverview>('/api/v1/users', signal ? { signal } : {});

export const fetchRoles = (signal?: AbortSignal) =>
  apiFetch<Role[]>('/api/v1/roles', signal ? { signal } : {});

export const fetchResponsibilities = (signal?: AbortSignal) =>
  apiFetch<ResponsibilityGroup[]>('/api/v1/responsibilities', signal ? { signal } : {});

export const signatureUrl = (user: Pick<UserAccount, 'id' | 'version'>) =>
  `/api/v1/users/${String(user.id)}/signature?v=${String(user.version)}`;

export const uploadSignature = (id: number, file: File) =>
  apiUpload<UserAccount>(`/api/v1/users/${String(id)}/signature`, file);

export const removeSignature = (id: number) =>
  apiFetch<UserAccount>(`/api/v1/users/${String(id)}/signature`, { method: 'DELETE' });

export const createUser = (body: NewUser) =>
  apiFetch<UserAccount>('/api/v1/users', { method: 'POST', body });

export const updateUser = (id: number, body: UserDetails & { version: number }) =>
  apiFetch<UserAccount>(`/api/v1/users/${String(id)}`, { method: 'PATCH', body });

export type UserAction = 'disable' | 'enable' | 'unlock' | 'two-step-reset' | 'end-sessions';

export const userAction = (id: number, action: UserAction) =>
  apiFetch<unknown>(`/api/v1/users/${String(id)}/${action}`, { method: 'POST' });

export const resetPassword = (id: number, temporaryPassword: string) =>
  apiFetch<UserAccount>(`/api/v1/users/${String(id)}/password-reset`, {
    method: 'POST',
    body: { temporaryPassword },
  });

export const createRole = (body: RoleInput) =>
  apiFetch<Role>('/api/v1/roles', { method: 'POST', body });

export const updateRole = (id: number, body: RoleInput) =>
  apiFetch<Role>(`/api/v1/roles/${String(id)}`, { method: 'PUT', body });

export const setRoleActive = (role: Role, active: boolean) =>
  apiFetch<Role>(
    `/api/v1/roles/${String(role.id)}/${active ? 'enable' : 'disable'}?version=${String(role.version)}`,
    { method: 'POST' },
  );
