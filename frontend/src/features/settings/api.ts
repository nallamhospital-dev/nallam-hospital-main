import { apiFetch } from '@/shared/api/http';

/** Server shapes of Settings → Hospital and Hospital Network Access (01-platform §8, §16). */

export interface SettingValue {
  key: string;
  value: string;
  version: number;
}

export interface SettingChange {
  key: string;
  value: string;
  version: number;
}

export interface AllowedNetwork {
  id: number;
  label: string;
  cidr: string;
  active: boolean;
  addedAt: string;
}

export interface NetworkSwitches {
  restrictStaff: boolean;
  restrictStaffVersion: number;
  ownerAnywhere: boolean;
  ownerAnywhereVersion: number;
}

export interface NetworkOverview {
  switches: NetworkSwitches;
  networks: AllowedNetwork[];
  yourAddress: string;
}

export interface SignInRules {
  idleMinutes: number;
  absoluteHours: number;
  singleSession: boolean;
  /** The Owner's own number (D-046); 0 when this system has no limit. */
  sessionsPerUser: number;
  lockoutAttempts: number;
  lockoutBaseMinutes: number;
  lockoutMaxHours: number;
  passwordMinLength: number;
  passwordHistory: number;
  productionStrength: boolean;
}

export const SIGN_IN_RULES_KEY = ['settings', 'security', 'sign-in-rules'] as const;

export function fetchSignInRules(signal?: AbortSignal): Promise<SignInRules> {
  return apiFetch('/api/v1/settings/security/sign-in-rules', signal ? { signal } : {});
}

export interface SessionLimit {
  maxSessionsPerUser: number;
  version: number;
}

export const SESSION_LIMIT_KEY = ['settings', 'security', 'sessions'] as const;
export const SESSION_LIMIT_CHOICES = [1, 2, 3, 4, 5] as const;

export function fetchSessionLimit(signal?: AbortSignal): Promise<SessionLimit> {
  return apiFetch('/api/v1/settings/security/sessions', signal ? { signal } : {});
}

export function saveSessionLimit(
  maxSessionsPerUser: number,
  version: number,
): Promise<SessionLimit> {
  return apiFetch('/api/v1/settings/security/sessions', {
    method: 'PUT',
    body: { maxSessionsPerUser, version },
  });
}

export const LAB_SETTINGS_KEY = ['settings', 'lab'] as const;

export function fetchLabSettings(signal?: AbortSignal): Promise<SettingValue[]> {
  return apiFetch('/api/v1/settings/lab', signal ? { signal } : {});
}

export function saveLabSettings(changes: SettingValue[]): Promise<SettingValue[]> {
  return apiFetch('/api/v1/settings/lab', { method: 'PATCH', body: { changes } });
}

export const HOSPITAL_SETTINGS_KEY = ['settings', 'hospital'] as const;
export const NETWORKS_KEY = ['settings', 'networks'] as const;

export function fetchHospitalSettings(signal?: AbortSignal): Promise<SettingValue[]> {
  return apiFetch('/api/v1/settings/hospital', signal ? { signal } : {});
}

export function saveHospitalSettings(changes: SettingChange[]): Promise<SettingValue[]> {
  return apiFetch('/api/v1/settings/hospital', { method: 'PATCH', body: { changes } });
}

export function fetchNetworks(signal?: AbortSignal): Promise<NetworkOverview> {
  return apiFetch('/api/v1/allowed-networks', signal ? { signal } : {});
}

export function addNetwork(label: string, address: string): Promise<AllowedNetwork> {
  return apiFetch('/api/v1/allowed-networks', { method: 'POST', body: { label, address } });
}

export function setNetworkActive(id: number, active: boolean): Promise<AllowedNetwork> {
  return apiFetch(`/api/v1/allowed-networks/${String(id)}/${active ? 'enable' : 'disable'}`, {
    method: 'POST',
  });
}

export function removeNetwork(id: number): Promise<void> {
  return apiFetch(`/api/v1/allowed-networks/${String(id)}`, { method: 'DELETE' });
}

export function saveNetworkSwitches(switches: NetworkSwitches): Promise<NetworkSwitches> {
  return apiFetch('/api/v1/allowed-networks/switches', { method: 'PUT', body: switches });
}

export interface Workstation {
  id: number;
  code: string;
  name: string;
  location: string | null;
  active: boolean;
  roleIds: number[];
  roleNames: string[];
  addedAt: string;
  thisComputer: boolean;
}

export interface WorkstationOverview {
  enforce: boolean;
  enforceVersion: number;
  thisComputerRegistered: boolean;
  list: Workstation[];
  roles: { id: number; name: string }[];
}

export const WORKSTATIONS_KEY = ['workstations'] as const;

export const fetchWorkstations = (signal?: AbortSignal) =>
  apiFetch<WorkstationOverview>('/api/v1/workstations', signal ? { signal } : {});

export const registerWorkstation = (body: { name: string; location: string; roleIds: number[] }) =>
  apiFetch<Workstation>('/api/v1/workstations', { method: 'POST', body });

export const revokeWorkstation = (id: number) =>
  apiFetch<undefined>(`/api/v1/workstations/${String(id)}/revoke`, { method: 'POST' });

export const setWorkstationLock = (enforce: boolean, version: number) =>
  apiFetch<WorkstationOverview>('/api/v1/workstations/enforce', {
    method: 'PUT',
    body: { enforce, version },
  });

export interface StockLocation {
  id: number;
  code: string;
  name: string;
  type: string;
  note: string | null;
}

export const STOCK_PLACES_KEY = ['settings', 'stock-places'] as const;

export const fetchStockPlaces = (signal?: AbortSignal) =>
  apiFetch<StockLocation[]>('/api/v1/masters/stock-locations', signal ? { signal } : {});
