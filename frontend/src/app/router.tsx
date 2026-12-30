import { createBrowserRouter, Navigate } from 'react-router';
import { ChangePasswordPage } from '@/features/auth/pages/ChangePasswordPage';
import { LoginPage } from '@/features/auth/pages/LoginPage';
import { ProfilePage } from '@/features/auth/pages/ProfilePage';
import { TwoStepSetupPage } from '@/features/auth/pages/TwoStepSetupPage';
import { RolesPage } from '@/features/users/pages/RolesPage';
import { UsersPage } from '@/features/users/pages/UsersPage';
import { LabSettingsPage } from '@/features/settings/pages/LabSettingsPage';
import { HospitalSettingsPage } from '@/features/settings/pages/HospitalSettingsPage';
import { AuditLogPage } from '@/features/audit/pages/AuditLogPage';
import { PatientProfilePage } from '@/features/patient/pages/PatientProfilePage';
import { PatientsPage } from '@/features/patient/pages/PatientsPage';
import { RegisterPatientPage } from '@/features/patient/pages/RegisterPatientPage';
import { WorkstationsPage } from '@/features/settings/pages/WorkstationsPage';
import { NetworkSettingsPage } from '@/features/settings/pages/NetworkSettingsPage';
import { SecuritySettingsPage } from '@/features/settings/pages/SecuritySettingsPage';
import { ApprovalsPage } from '@/features/approvals/pages/ApprovalsPage';
import { BillPage } from '@/features/billing/pages/BillPage';
import { BillingDeskPage } from '@/features/billing/pages/BillingDeskPage';
import { DayClosingPage } from '@/features/billing/pages/DayClosingPage';
import { BillPrintPage } from '@/features/billing/pages/BillPrintPage';
import { BillRegisterPage } from '@/features/billing/pages/BillRegisterPage';
import { NewBillPage } from '@/features/billing/pages/NewBillPage';
import { DoctorQueuePage } from '@/features/op/pages/DoctorQueuePage';
import { NewVisitPage } from '@/features/op/pages/NewVisitPage';
import { OpDeskPage } from '@/features/op/pages/OpDeskPage';
import { OpRegisterPage } from '@/features/op/pages/OpRegisterPage';
import { OpSheetPrintPage } from '@/features/op/pages/OpSheetPrintPage';
import { TokenDisplayPage } from '@/features/op/pages/TokenDisplayPage';
import { VisitPage } from '@/features/op/pages/VisitPage';
import { VitalsQueuePage } from '@/features/op/pages/VitalsQueuePage';
import { LabTestEditorPage } from '@/features/lab/pages/LabTestEditorPage';
import { LabDisplayPage } from '@/features/lab/pages/LabDisplayPage';
import { LabLabelsPage } from '@/features/lab/pages/LabLabelsPage';
import { LabReportPage } from '@/features/lab/pages/LabReportPage';
import { LabStockPage } from '@/features/lab/pages/LabStockPage';
import { LabTestsPage } from '@/features/lab/pages/LabTestsPage';
import { LabVisitPage } from '@/features/lab/pages/LabVisitPage';
import { NotifiablePage } from '@/features/lab/pages/NotifiablePage';
import { ReportDeskPage } from '@/features/lab/pages/ReportDeskPage';
import { LabWorklistPage } from '@/features/lab/pages/LabWorklistPage';
import { ServiceCounterPage } from '@/features/services/pages/ServiceCounterPage';
import { ServiceReconciliationPage } from '@/features/services/pages/ServiceReconciliationPage';
import { PharmacyInsightsPage } from '@/features/pharmacy/pages/PharmacyInsightsPage';
import { PharmacySalePage } from '@/features/pharmacy/pages/PharmacySalePage';
import { ReturnsPage } from '@/features/pharmacy/pages/ReturnsPage';
import { SalePage } from '@/features/pharmacy/pages/SalePage';
import { SalePrintPage } from '@/features/pharmacy/pages/SalePrintPage';
import { SalesRegisterPage } from '@/features/pharmacy/pages/SalesRegisterPage';
import { StockCountPage } from '@/features/pharmacy/pages/StockCountPage';
import { ReceiptPage } from '@/features/payments/pages/ReceiptPage';
import { MyShiftPage } from '@/features/shifts/pages/MyShiftPage';
import { ShiftRegisterPage } from '@/features/shifts/pages/ShiftRegisterPage';
import { ShiftReportPage } from '@/features/shifts/pages/ShiftReportPage';
import { BatchesPage } from '@/features/store/pages/BatchesPage';
import { CorrectionsPage } from '@/features/store/pages/CorrectionsPage';
import { InsightsPage } from '@/features/store/pages/InsightsPage';
import { StoreLogPage } from '@/features/store/pages/StoreLogPage';
import { LabelsPage } from '@/features/store/pages/LabelsPage';
import { MyStockPage } from '@/features/store/pages/MyStockPage';
import { RequestsPage } from '@/features/store/pages/RequestsPage';
import { GrnPage } from '@/features/store/pages/GrnPage';
import { ReceiveStockPage } from '@/features/store/pages/ReceiveStockPage';
import { ReceivedStockPage } from '@/features/store/pages/ReceivedStockPage';
import { StockHistoryPage } from '@/features/store/pages/StockHistoryPage';
import { PharmacyStockPage, StoreStockPage } from '@/features/store/pages/StoreStockPage';
import { TransfersPage } from '@/features/store/pages/TransfersPage';
import { RequireAuth } from './auth/RequireAuth';
import { ClinicalMastersPage } from '@/features/masters/pages/ClinicalMastersPage';
import { ItemListPage } from '@/features/masters/pages/ItemListPage';
import { SuppliersPage } from '@/features/masters/pages/SuppliersPage';
import { StockPlacesPage } from '@/features/settings/pages/StockPlacesPage';
import { RequirePermission } from './auth/RequirePermission';
import type { RouteMeta } from './layout/routeMeta';
import { AlertsPage } from './pages/AlertsPage';
import { HelpPage } from './pages/HelpPage';
import { HomePage } from './pages/HomePage';
import { NotAllowedPage } from './pages/NotAllowedPage';
import { NotFoundPage } from './pages/NotFoundPage';

const meta = (title: string): RouteMeta => ({ title });

// Routes keep the demo's paths (K02); each module adds its own when its pages are built.
export const router = createBrowserRouter([
  { path: '/login', element: <LoginPage /> },
  {
    element: <RequireAuth />,
    children: [
      { path: '/', element: <Navigate to="/home" replace /> },
      { path: '/home', element: <HomePage />, handle: meta('Home') },
      {
        path: '/profile/password',
        element: <ChangePasswordPage />,
        handle: meta('Change password'),
      },
      {
        path: '/profile/two-step',
        element: <TwoStepSetupPage />,
        handle: meta('Two-step sign-in'),
      },
      { path: '/not-allowed', element: <NotAllowedPage />, handle: meta('Access restricted') },
      { path: '/profile', element: <ProfilePage />, handle: meta('My Profile') },
      { path: '/help', element: <HelpPage />, handle: meta('Help & Support') },
      {
        element: <RequirePermission code="alerts.view" />,
        children: [{ path: '/alerts', element: <AlertsPage />, handle: meta('Alerts') }],
      },
      {
        element: <RequirePermission code="inventory.view" />,
        children: [
          { path: '/store/stock', element: <StoreStockPage />, handle: meta('Store Stock') },
          {
            path: '/pharmacy/stock',
            element: <PharmacyStockPage />,
            handle: meta('Pharmacy Stock'),
          },
        ],
      },
      {
        element: <RequirePermission anyOf={['stock.request', 'stock.issue']} />,
        children: [
          { path: '/requests', element: <RequestsPage />, handle: meta('Stock Requests') },
        ],
      },
      {
        element: <RequirePermission code="stock.request" />,
        children: [
          { path: '/my-stock', element: <MyStockPage />, handle: meta('Department Stock') },
        ],
      },
      {
        element: <RequirePermission code="store.transfer" />,
        children: [
          { path: '/store/log', element: <StoreLogPage />, handle: meta('Store Log') },
          { path: '/store/insights', element: <InsightsPage />, handle: meta('Stock Insights') },
        ],
      },
      {
        element: <RequirePermission anyOf={['hbill.collect', 'op.bill']} />,
        children: [
          { path: '/billing/desk', element: <BillingDeskPage />, handle: meta('Billing Desk') },
        ],
      },
      {
        element: (
          <RequirePermission
            anyOf={['reports.view', 'shift.report', 'hospital.closing', 'op.bill']}
          />
        ),
        children: [
          { path: '/billing/closing', element: <DayClosingPage />, handle: meta('Day Closing') },
        ],
      },
      {
        element: <RequirePermission code="batch.view" />,
        children: [
          { path: '/batches', element: <BatchesPage />, handle: meta('Expiry & Batches') },
        ],
      },
      {
        element: <RequirePermission code="labels.print" />,
        children: [{ path: '/labels', element: <LabelsPage />, handle: meta('Barcode Labels') }],
      },
      {
        element: <RequirePermission code="grn.create" />,
        children: [
          { path: '/grn/new', element: <ReceiveStockPage />, handle: meta('Receive Stock') },
        ],
      },
      {
        element: <RequirePermission code="grn.view" />,
        children: [
          { path: '/grn', element: <ReceivedStockPage />, handle: meta('Received Stock') },
          { path: '/grn/:id', element: <GrnPage />, handle: meta('Received Stock') },
        ],
      },
      {
        element: <RequirePermission code="store.transfer" />,
        children: [
          { path: '/transfers', element: <TransfersPage />, handle: meta('Store → Pharmacy') },
        ],
      },
      {
        element: <RequirePermission code="adjustment.view" />,
        children: [
          { path: '/adjustments', element: <CorrectionsPage />, handle: meta('Stock Corrections') },
        ],
      },
      {
        element: <RequirePermission code="movement.view" />,
        children: [
          { path: '/movements', element: <StockHistoryPage />, handle: meta('Stock History') },
        ],
      },
      {
        element: <RequirePermission anyOf={['hbill.create', 'billing.walkin']} />,
        children: [{ path: '/billing/new', element: <NewBillPage />, handle: meta('New Bill') }],
      },
      {
        element: <RequirePermission anyOf={['hbill.view', 'billing.view']} />,
        children: [
          { path: '/billing/bills', element: <BillRegisterPage />, handle: meta('Bill Register') },
          { path: '/billing/bills/:id', element: <BillPage />, handle: meta('Bill') },
          { path: '/billing/print/:id', element: <BillPrintPage />, handle: meta('Print bill') },
        ],
      },
      {
        element: <RequirePermission code="orders.view" />,
        children: [
          { path: '/services', element: <ServiceCounterPage />, handle: meta('Service Counter') },
        ],
      },
      {
        element: <RequirePermission code="management.view" />,
        children: [
          {
            path: '/services/reconciliation',
            element: <ServiceReconciliationPage />,
            handle: meta('Services: Requested vs Billed vs Done'),
          },
        ],
      },
      {
        element: <RequirePermission code="lab.view" />,
        children: [
          { path: '/lab', element: <LabWorklistPage />, handle: meta('Lab Worklist') },
          { path: '/lab/visits/:id', element: <LabVisitPage />, handle: meta('Lab Patient') },
          {
            path: '/lab/visits/:id/report',
            element: <LabReportPage />,
            handle: meta('Lab Report'),
          },
          {
            path: '/lab/visits/:id/labels',
            element: <LabLabelsPage />,
            handle: meta('Labels & Sheet'),
          },
          { path: '/lab/display', element: <LabDisplayPage />, handle: meta('Lab Token Screen') },
        ],
      },
      {
        element: <RequirePermission code="lab.kits" />,
        children: [{ path: '/lab/stock', element: <LabStockPage />, handle: meta('Lab Stock') }],
      },
      {
        element: <RequirePermission code="lab.deliver" />,
        children: [
          { path: '/lab/reports', element: <ReportDeskPage />, handle: meta('Report Desk') },
        ],
      },
      {
        element: <RequirePermission code="lab.work" />,
        children: [
          {
            path: '/lab/notifiable',
            element: <NotifiablePage />,
            handle: meta('Notification Register'),
          },
        ],
      },
      {
        element: <RequirePermission code="labtest.view" />,
        children: [
          { path: '/lab/tests', element: <LabTestsPage />, handle: meta('Lab Tests') },
          { path: '/lab/tests/:id', element: <LabTestEditorPage />, handle: meta('Lab Test') },
        ],
      },
      {
        element: <RequirePermission code="labtest.manage" />,
        children: [
          { path: '/lab/tests/new', element: <LabTestEditorPage />, handle: meta('Add Lab Test') },
        ],
      },
      {
        element: <RequirePermission code="op.view" />,
        children: [
          { path: '/op', element: <OpDeskPage />, handle: meta('OP Desk') },
          { path: '/op/visits', element: <OpRegisterPage />, handle: meta('OP Register') },
          { path: '/op/display', element: <TokenDisplayPage />, handle: meta('Token Screen') },
        ],
      },
      {
        element: <RequirePermission code="op.register" />,
        children: [{ path: '/op/new', element: <NewVisitPage />, handle: meta('New OP Visit') }],
      },
      {
        element: <RequirePermission code="op.vitals" />,
        children: [
          { path: '/op/vitals', element: <VitalsQueuePage />, handle: meta('Vitals Queue') },
        ],
      },
      {
        element: <RequirePermission code="op.consult" />,
        children: [
          { path: '/op/queue', element: <DoctorQueuePage />, handle: meta('Doctor Queue') },
        ],
      },
      {
        element: <RequirePermission anyOf={['op.view', 'op.register', 'op.consult']} />,
        children: [
          { path: '/op/visits/:id', element: <VisitPage />, handle: meta('OP Visit') },
          {
            path: '/op/visits/:id/print',
            element: <OpSheetPrintPage />,
            handle: meta('Print OP sheet'),
          },
        ],
      },
      {
        element: <RequirePermission code="pharmacy.bill" />,
        children: [
          { path: '/pharmacy/bill', element: <PharmacySalePage />, handle: meta('Pharmacy Sale') },
          { path: '/pharmacy/returns', element: <ReturnsPage />, handle: meta('Sales Returns') },
        ],
      },
      {
        element: (
          <RequirePermission
            anyOf={['pharmacy.bill', 'pharmacy.history', 'pharmacy.return.approve']}
          />
        ),
        children: [
          {
            path: '/pharmacy/bills',
            element: <SalesRegisterPage />,
            handle: meta('Pharmacy Bills'),
          },
          { path: '/pharmacy/bills/:id', element: <SalePage />, handle: meta('Pharmacy Bill') },
          {
            path: '/pharmacy/print/:id',
            element: <SalePrintPage />,
            handle: meta('Print pharmacy bill'),
          },
        ],
      },
      {
        element: <RequirePermission anyOf={['stockcount.do', 'stockcount.review']} />,
        children: [
          {
            path: '/pharmacy/count',
            element: <StockCountPage />,
            handle: meta('Daily Stock Count'),
          },
        ],
      },
      {
        element: <RequirePermission anyOf={['pharmacy.dashboard', 'reports.view']} />,
        children: [
          {
            path: '/pharmacy/insights',
            element: <PharmacyInsightsPage />,
            handle: meta('Sales Insights'),
          },
        ],
      },
      {
        element: <RequirePermission code="approvals.view" />,
        children: [{ path: '/approvals', element: <ApprovalsPage />, handle: meta('Approvals') }],
      },
      {
        element: <RequirePermission code="shift.own" />,
        children: [{ path: '/shifts', element: <MyShiftPage />, handle: meta('My Shift') }],
      },
      {
        element: <RequirePermission code="shift.report" />,
        children: [
          {
            path: '/shifts/register',
            element: <ShiftRegisterPage />,
            handle: meta('Shift Register'),
          },
        ],
      },
      // The server decides: the cashier, the receiver and holders of shift.report.
      { path: '/shifts/:id', element: <ShiftReportPage />, handle: meta('Shift Report') },
      {
        element: <RequirePermission code="patient.view" />,
        children: [
          { path: '/receipts/:receiptNo', element: <ReceiptPage />, handle: meta('Receipt') },
        ],
      },
      {
        element: <RequirePermission code="users.manage" />,
        children: [{ path: '/users', element: <UsersPage />, handle: meta('User Accounts') }],
      },
      {
        element: <RequirePermission code="roles.manage" />,
        children: [{ path: '/users/roles', element: <RolesPage />, handle: meta('User Accounts') }],
      },
      {
        element: <RequirePermission code="settings.manage" />,
        children: [
          { path: '/settings', element: <HospitalSettingsPage />, handle: meta('Settings') },
          { path: '/settings/lab', element: <LabSettingsPage />, handle: meta('Settings') },
          {
            path: '/settings/security',
            element: <SecuritySettingsPage />,
            handle: meta('Settings'),
          },
          {
            path: '/settings/stock-places',
            element: <StockPlacesPage />,
            handle: meta('Settings'),
          },
        ],
      },
      {
        element: <RequirePermission code="network.manage" />,
        children: [
          { path: '/settings/network', element: <NetworkSettingsPage />, handle: meta('Settings') },
          {
            path: '/settings/workstations',
            element: <WorkstationsPage />,
            handle: meta('Settings'),
          },
        ],
      },
      // Inside the signed-in area, so an unknown address never shows whether a page exists.
      {
        element: <RequirePermission code="patient.register" />,
        children: [
          {
            path: '/patients/new',
            element: <RegisterPatientPage />,
            handle: meta('Register Patient'),
          },
        ],
      },
      {
        element: <RequirePermission code="patient.view" />,
        children: [
          { path: '/patients', element: <PatientsPage />, handle: meta('Patients') },
          { path: '/patients/:id', element: <PatientProfilePage />, handle: meta('Patient') },
        ],
      },
      {
        element: <RequirePermission code="clinical.masters" />,
        children: [
          {
            path: '/clinical/masters',
            element: <ClinicalMastersPage tab="doctors" />,
            handle: meta('Doctors, Beds & Tariff'),
          },
          {
            path: '/clinical/masters/tariff',
            element: <ClinicalMastersPage tab="tariff" />,
            handle: meta('Doctors, Beds & Tariff'),
          },
          {
            path: '/clinical/masters/beds',
            element: <ClinicalMastersPage tab="beds" />,
            handle: meta('Doctors, Beds & Tariff'),
          },
        ],
      },
      {
        element: <RequirePermission code="medicine.view" />,
        children: [{ path: '/medicines', element: <ItemListPage />, handle: meta('Item List') }],
      },
      {
        element: <RequirePermission code="supplier.view" />,
        children: [{ path: '/suppliers', element: <SuppliersPage />, handle: meta('Suppliers') }],
      },
      {
        element: <RequirePermission code="audit.view" />,
        children: [{ path: '/audit', element: <AuditLogPage />, handle: meta('Audit Log') }],
      },
      { path: '*', element: <NotFoundPage />, handle: meta('Page not found') },
    ],
  },
]);
