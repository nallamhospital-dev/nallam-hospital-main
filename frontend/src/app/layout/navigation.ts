import {
  ChartColumn,
  FlaskConical,
  Microscope,
  HeartPulse,
  ListOrdered,
  ShoppingCart,
  Syringe,
  Scale,
  Stethoscope,
  TrendingUp,
  Undo2,
  UserRoundPlus,
  Landmark,
  ScrollText,
  Barcode,
  Boxes,
  CalendarX,
  ClipboardList,
  ArrowRightLeft,
  ClipboardCheck,
  PackageCheck,
  PackagePlus,
  Warehouse,
  BellRing,
  Building2,
  CalendarClock,
  FileText,
  Inbox,
  History,
  List,
  House,
  LifeBuoy,
  ReceiptText,
  Settings,
  Timer,
  Truck,
  UserCog,
  UserPlus,
  UsersRound,
  type LucideIcon,
} from 'lucide-react';

/**
 * The sidebar, in the demo's order and wording (reference/prototype/assets/js/app.js NAV).
 * An item shows when the user holds its responsibility; menus are never chosen by role name,
 * because roles are made by the Super Admin (D-027). Each module adds its items when its pages
 * are built, so the menu never links to a page that does not exist yet.
 */
export interface NavItem {
  id: string;
  label: string;
  icon: LucideIcon;
  to: string;
  /** Shown when the user holds any of these responsibilities; none means every signed-in user. */
  anyOf?: readonly string[];
}

export interface NavSection {
  title: string | null;
  items: readonly NavItem[];
}

export const NAVIGATION: readonly NavSection[] = [
  {
    title: null,
    items: [
      { id: 'home', label: 'Home', icon: House, to: '/home' },
      {
        id: 'approvals',
        label: 'Approvals',
        icon: Inbox,
        to: '/approvals',
        anyOf: ['approvals.view'],
      },
      { id: 'alerts', label: 'Alerts', icon: BellRing, to: '/alerts', anyOf: ['alerts.view'] },
    ],
  },
  {
    title: 'Patients',
    items: [
      {
        id: 'patient-new',
        label: 'Register Patient',
        icon: UserPlus,
        to: '/patients/new',
        anyOf: ['patient.register'],
      },
      {
        id: 'patients',
        label: 'Patients',
        icon: UsersRound,
        to: '/patients',
        anyOf: ['patient.view'],
      },
    ],
  },
  {
    title: 'Billing · Main Counter',
    items: [
      {
        id: 'bill-new',
        label: 'New Bill',
        icon: ReceiptText,
        to: '/billing/new',
        anyOf: ['hbill.create', 'billing.walkin'],
      },
      {
        id: 'billing-desk',
        label: 'Billing Desk',
        icon: ClipboardList,
        to: '/billing/desk',
        anyOf: ['hbill.collect', 'op.bill'],
      },
      {
        id: 'bills',
        label: 'Bill Register',
        icon: FileText,
        to: '/billing/bills',
        anyOf: ['hbill.view', 'billing.view'],
      },
      {
        id: 'day-closing',
        label: 'Day Closing',
        icon: Landmark,
        to: '/billing/closing',
        anyOf: ['reports.view', 'shift.report', 'hospital.closing', 'op.bill'],
      },
      { id: 'shift', label: 'My Shift', icon: Timer, to: '/shifts', anyOf: ['shift.own'] },
    ],
  },
  {
    title: 'Outpatient (OP)',
    items: [
      { id: 'op-desk', label: 'OP Desk', icon: Stethoscope, to: '/op', anyOf: ['op.view'] },
      {
        id: 'op-new',
        label: 'New OP Visit',
        icon: UserRoundPlus,
        to: '/op/new',
        anyOf: ['op.register'],
      },
      {
        id: 'op-vitals',
        label: 'Vitals Queue',
        icon: HeartPulse,
        to: '/op/vitals',
        anyOf: ['op.vitals'],
      },
      {
        id: 'op-queue',
        label: 'Doctor Queue',
        icon: ListOrdered,
        to: '/op/queue',
        anyOf: ['op.consult'],
      },
      {
        id: 'op-visits',
        label: 'OP Register',
        icon: ClipboardList,
        to: '/op/visits',
        anyOf: ['op.view'],
      },
    ],
  },
  {
    title: 'Billing · Pharmacy',
    items: [
      {
        id: 'ph-bill',
        label: 'Pharmacy Sale',
        icon: ShoppingCart,
        to: '/pharmacy/bill',
        anyOf: ['pharmacy.bill'],
      },
      {
        id: 'ph-bills',
        label: 'Pharmacy Bills',
        icon: ReceiptText,
        to: '/pharmacy/bills',
        anyOf: ['pharmacy.bill', 'pharmacy.history', 'pharmacy.return.approve'],
      },
      {
        id: 'ph-returns',
        label: 'Sales Returns',
        icon: Undo2,
        to: '/pharmacy/returns',
        anyOf: ['pharmacy.bill'],
      },
      {
        id: 'ph-count',
        label: 'Daily Stock Count',
        icon: ClipboardCheck,
        to: '/pharmacy/count',
        anyOf: ['stockcount.do', 'stockcount.review'],
      },
    ],
  },
  {
    title: 'Services',
    items: [
      {
        id: 'svc',
        label: 'Service Counter',
        icon: Syringe,
        to: '/services',
        anyOf: ['orders.view'],
      },
    ],
  },
  {
    title: 'Laboratory',
    items: [
      {
        id: 'lab-worklist',
        label: 'Lab Worklist',
        icon: Microscope,
        to: '/lab',
        anyOf: ['lab.view'],
      },
      {
        id: 'lab-reports',
        label: 'Report Desk',
        icon: FileText,
        to: '/lab/reports',
        anyOf: ['lab.deliver'],
      },
      {
        id: 'lab-notifiable',
        label: 'Notification Register',
        icon: ClipboardList,
        to: '/lab/notifiable',
        anyOf: ['lab.work'],
      },
      {
        id: 'lab-stock',
        label: 'Lab Stock',
        icon: Boxes,
        to: '/lab/stock',
        anyOf: ['lab.kits'],
      },
      {
        id: 'lab-tests',
        label: 'Lab Tests',
        icon: FlaskConical,
        to: '/lab/tests',
        anyOf: ['labtest.view'],
      },
    ],
  },
  {
    title: 'Stock',
    items: [
      {
        id: 'store-stock',
        label: 'Store Stock',
        icon: Warehouse,
        to: '/store/stock',
        anyOf: ['inventory.view'],
      },
      {
        id: 'pharmacy-stock',
        label: 'Pharmacy Stock',
        icon: Boxes,
        to: '/pharmacy/stock',
        anyOf: ['inventory.view'],
      },
      {
        id: 'store-log',
        label: 'Store Log',
        icon: ScrollText,
        to: '/store/log',
        anyOf: ['store.transfer'],
      },
      {
        id: 'requests',
        label: 'Stock Requests',
        icon: ClipboardList,
        to: '/requests',
        anyOf: ['stock.request', 'stock.issue'],
      },
      {
        id: 'my-stock',
        label: 'Department Stock',
        icon: Boxes,
        to: '/my-stock',
        anyOf: ['stock.request'],
      },
      {
        id: 'grn-new',
        label: 'Receive Stock',
        icon: PackagePlus,
        to: '/grn/new',
        anyOf: ['grn.create'],
      },
      { id: 'grn', label: 'Received Stock', icon: PackageCheck, to: '/grn', anyOf: ['grn.view'] },
      {
        id: 'medicines',
        label: 'Item List',
        icon: List,
        to: '/medicines',
        anyOf: ['medicine.view'],
      },
      {
        id: 'transfers',
        label: 'Store → Pharmacy',
        icon: ArrowRightLeft,
        to: '/transfers',
        anyOf: ['store.transfer'],
      },
      {
        id: 'batches',
        label: 'Expiry & Batches',
        icon: CalendarX,
        to: '/batches',
        anyOf: ['batch.view'],
      },
      {
        id: 'labels',
        label: 'Barcode Labels',
        icon: Barcode,
        to: '/labels',
        anyOf: ['labels.print'],
      },
      {
        id: 'adjustments',
        label: 'Stock Corrections',
        icon: ClipboardCheck,
        to: '/adjustments',
        anyOf: ['adjustment.view'],
      },
      {
        id: 'ph-dash',
        label: 'Sales Insights',
        icon: TrendingUp,
        to: '/pharmacy/insights',
        anyOf: ['pharmacy.dashboard', 'reports.view'],
      },
      {
        id: 'insights',
        label: 'Stock Insights',
        icon: ChartColumn,
        to: '/store/insights',
        anyOf: ['store.transfer'],
      },
      {
        id: 'movements',
        label: 'Stock History',
        icon: History,
        to: '/movements',
        anyOf: ['movement.view'],
      },
    ],
  },
  {
    title: 'Business',
    items: [
      {
        id: 'suppliers',
        label: 'Suppliers',
        icon: Truck,
        to: '/suppliers',
        anyOf: ['supplier.view'],
      },
      {
        id: 'shift-reg',
        label: 'Shift Register',
        icon: CalendarClock,
        to: '/shifts/register',
        anyOf: ['shift.report'],
      },
      {
        id: 'svc-recon',
        label: 'Service Reconciliation',
        icon: Scale,
        to: '/services/reconciliation',
        anyOf: ['management.view'],
      },
    ],
  },
  {
    title: 'System',
    items: [
      {
        id: 'users',
        label: 'User Accounts',
        icon: UserCog,
        to: '/users',
        anyOf: ['users.manage'],
      },
      {
        id: 'settings',
        label: 'Settings',
        icon: Settings,
        to: '/settings',
        anyOf: ['settings.manage'],
      },
      {
        id: 'clinical-masters',
        label: 'Doctors, Beds & Tariff',
        icon: Building2,
        to: '/clinical/masters',
        anyOf: ['clinical.masters'],
      },
      {
        id: 'audit',
        label: 'Audit Log',
        icon: History,
        to: '/audit',
        anyOf: ['audit.view'],
      },
      { id: 'help', label: 'Help', icon: LifeBuoy, to: '/help' },
    ],
  },
];

/** The sections the user may see, with empty sections left out. */
export function visibleNavigation(permissions: readonly string[]): NavSection[] {
  const held = new Set(permissions);
  return NAVIGATION.map((section) => ({
    title: section.title,
    items: section.items.filter((item) => !item.anyOf || item.anyOf.some((p) => held.has(p))),
  })).filter((section) => section.items.length > 0);
}

/**
 * The one item the open page belongs to: the longest address that contains it, so /shifts/register
 * marks Shift Register and not My Shift as well.
 */
export function activeItem(sections: readonly NavSection[], pathname: string): string | null {
  const here = sections
    .flatMap((s) => s.items)
    .filter((i) => pathname === i.to || pathname.startsWith(`${i.to}/`))
    .sort((a, b) => b.to.length - a.to.length);
  return here[0]?.id ?? null;
}
