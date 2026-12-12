import type { Me } from '@/shared/api/auth';

export function aUser(overrides: Partial<Me> = {}): Me {
  return {
    id: 7,
    username: 'reception1',
    fullName: 'Priya Raman',
    designation: 'Front office',
    role: { code: 'RECEPTION', name: 'Reception' },
    stage: 'FULL',
    twoStepEnabled: false,
    twoStepAvailable: true,
    permissions: ['patient.view'],
    previousSignIn: null,
    businessDate: '2026-12-10',
    serverTime: '2026-12-10T10:00:00+05:30',
    idleMinutes: 30,
    passwordRules: {
      minLength: 12,
      description:
        'Password must be 12 or more characters and not a common or recently used password.',
    },
    preferences: { theme: 'LIGHT', sidebarCollapsed: false },
    environment: 'PRODUCTION',
    ...overrides,
  };
}
