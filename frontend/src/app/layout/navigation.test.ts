import permissionsJson from '../../../../backend/src/main/resources/security/permissions.json';
import { activeItem, visibleNavigation } from './navigation';

describe('visibleNavigation', () => {
  it('shows Home to everyone and drops sections with nothing allowed', () => {
    const sections = visibleNavigation([]);
    expect(sections.flatMap((s) => s.items.map((i) => i.label))).toEqual(['Home', 'Help']);
    expect(sections.map((s) => s.title)).toEqual([null, 'System']);
  });

  it('adds an item when the user holds its responsibility', () => {
    const labels = visibleNavigation(['settings.manage']).flatMap((s) =>
      s.items.map((i) => i.label),
    );
    expect(labels).toEqual(['Home', 'Settings', 'Help']);
  });
});

interface Catalogue {
  roles: { id: string; permissions: string[] }[];
}

// The server's own list of starting roles (D-017), so the menus are checked against the real roles.
const catalogue: Catalogue = permissionsJson;

const menuOf = (roleId: string) =>
  visibleNavigation(catalogue.roles.find((r) => r.id === roleId)?.permissions ?? []).flatMap((s) =>
    s.items.map((i) => i.label),
  );

describe('each starting role sees only its own menus (Phases 1–7 done-when, Store slice 2)', () => {
  it.each([
    [
      'SUPER_ADMIN',
      [
        'Home',
        'Approvals',
        'Alerts',
        'Register Patient',
        'Patients',
        'New Bill',
        'Billing Desk',
        'Bill Register',
        'Day Closing',
        'My Shift',
        'OP Desk',
        'New OP Visit',
        'Vitals Queue',
        'Doctor Queue',
        'OP Register',
        'Pharmacy Sale',
        'Pharmacy Bills',
        'Sales Returns',
        'Daily Stock Count',
        'Service Counter',
        'Lab Worklist',
        'Report Desk',
        'Notification Register',
        'Lab Stock',
        'Lab Tests',
        'Store Stock',
        'Pharmacy Stock',
        'Store Log',
        'Stock Requests',
        'Department Stock',
        'Receive Stock',
        'Received Stock',
        'Item List',
        'Store → Pharmacy',
        'Expiry & Batches',
        'Barcode Labels',
        'Stock Corrections',
        'Sales Insights',
        'Stock Insights',
        'Stock History',
        'Suppliers',
        'Shift Register',
        'Service Reconciliation',
        'User Accounts',
        'Settings',
        'Doctors, Beds & Tariff',
        'Audit Log',
        'Help',
      ],
    ],
    [
      'ADMIN',
      [
        'Home',
        'Approvals',
        'Alerts',
        'Patients',
        'Bill Register',
        'Pharmacy Bills',
        'Daily Stock Count',
        'Service Counter',
        'Lab Worklist',
        'Lab Stock',
        'Lab Tests',
        'Stock Requests',
        'Department Stock',
        'Stock Corrections',
        'Audit Log',
        'Help',
      ],
    ],
    [
      'RECEPTION',
      [
        'Home',
        'Alerts',
        'Register Patient',
        'Patients',
        'New Bill',
        'Billing Desk',
        'Bill Register',
        'Day Closing',
        'My Shift',
        'OP Desk',
        'New OP Visit',
        'OP Register',
        'Service Counter',
        'Lab Worklist',
        'Report Desk',
        'Lab Tests',
        'Stock Requests',
        'Department Stock',
        'Help',
      ],
    ],
    [
      'PHARMACY_STAFF',
      [
        'Home',
        'Alerts',
        'Register Patient',
        'Patients',
        'My Shift',
        'Pharmacy Sale',
        'Pharmacy Bills',
        'Sales Returns',
        'Daily Stock Count',
        'Store Stock',
        'Pharmacy Stock',
        'Stock Requests',
        'Department Stock',
        'Item List',
        'Expiry & Batches',
        'Barcode Labels',
        'Stock Corrections',
        'Sales Insights',
        'Stock History',
        'Suppliers',
        'Help',
      ],
    ],
    [
      'STORE_INCHARGE',
      [
        'Home',
        'Approvals',
        'Alerts',
        'Store Stock',
        'Pharmacy Stock',
        'Store Log',
        'Stock Requests',
        'Department Stock',
        'Receive Stock',
        'Received Stock',
        'Item List',
        'Store → Pharmacy',
        'Expiry & Batches',
        'Barcode Labels',
        'Stock Corrections',
        'Stock Insights',
        'Stock History',
        'Suppliers',
        'Help',
      ],
    ],
    [
      'LAB',
      [
        'Home',
        'Alerts',
        'Patients',
        'Service Counter',
        'Lab Worklist',
        'Report Desk',
        'Notification Register',
        'Lab Stock',
        'Lab Tests',
        'Stock Requests',
        'Department Stock',
        'Help',
      ],
    ],
    [
      'MRD',
      [
        'Home',
        'Alerts',
        'Patients',
        'Service Counter',
        'Lab Worklist',
        'Lab Tests',
        'Stock Requests',
        'Department Stock',
        'Help',
      ],
    ],
    [
      'SERVICE_COUNTER',
      [
        'Home',
        'Alerts',
        'Patients',
        'Service Counter',
        'Stock Requests',
        'Department Stock',
        'Help',
      ],
    ],
    ['DOCTOR', ['Home', 'Alerts', 'Patients', 'OP Desk', 'Doctor Queue', 'OP Register', 'Help']],
    [
      'NURSE',
      [
        'Home',
        'Alerts',
        'Patients',
        'OP Desk',
        'Vitals Queue',
        'OP Register',
        'Stock Requests',
        'Department Stock',
        'Help',
      ],
    ],
    [
      'BILLING',
      [
        'Home',
        'Alerts',
        'Patients',
        'New Bill',
        'Billing Desk',
        'Bill Register',
        'Day Closing',
        'My Shift',
        'OP Desk',
        'OP Register',
        'Stock Requests',
        'Department Stock',
        'Help',
      ],
    ],
  ])('%s', (role, expected) => {
    expect(menuOf(role)).toEqual(expected);
  });

  it('covers every starting role', () => {
    expect(catalogue.roles).toHaveLength(11);
  });
});

it.each([
  ['/patients', 'Patients'],
  ['/patients/new', 'Register Patient'],
  ['/patients/7', 'Patients'],
  ['/shifts/register', 'Shift Register'],
  ['/op/new', 'New OP Visit'],
  ['/nowhere', undefined],
])('%s marks only %s', (path, label) => {
  const all = visibleNavigation(
    catalogue.roles.find((r) => r.id === 'SUPER_ADMIN')?.permissions ?? [],
  );
  const id = activeItem(all, path);
  expect(all.flatMap((s) => s.items).find((i) => i.id === id)?.label).toBe(label);
});
