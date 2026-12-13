import permissionsJson from '../../../../backend/src/main/resources/security/permissions.json';
import { visibleNavigation } from './navigation';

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

describe('each starting role sees only its own menus (Phases 1–5 done-when, Store slice 2)', () => {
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
        'Store Stock',
        'Store Log',
        'Stock Requests',
        'My Stock',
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
        'Shift Register',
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
        'Stock Requests',
        'My Stock',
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
        'Stock Requests',
        'My Stock',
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
        'Store Stock',
        'Stock Requests',
        'My Stock',
        'Item List',
        'Expiry & Batches',
        'Barcode Labels',
        'Stock Corrections',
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
        'Store Log',
        'Stock Requests',
        'My Stock',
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
    ['LAB', ['Home', 'Alerts', 'Patients', 'Stock Requests', 'My Stock', 'Help']],
    ['MRD', ['Home', 'Alerts', 'Patients', 'Stock Requests', 'My Stock', 'Help']],
    ['SERVICE_COUNTER', ['Home', 'Alerts', 'Patients', 'Stock Requests', 'My Stock', 'Help']],
    ['DOCTOR', ['Home', 'Alerts', 'Patients', 'Help']],
    ['NURSE', ['Home', 'Alerts', 'Patients', 'Stock Requests', 'My Stock', 'Help']],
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
        'Stock Requests',
        'My Stock',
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
