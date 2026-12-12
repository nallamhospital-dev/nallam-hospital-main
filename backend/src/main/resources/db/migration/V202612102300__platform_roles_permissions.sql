-- Roles, permission codes and the role matrix (D-017, K03). Generated from
-- src/main/resources/security/permissions.json; PermissionCatalogueIT fails if they drift.

CREATE TABLE roles (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  code        VARCHAR(32)  NOT NULL,
  name        VARCHAR(60)  NOT NULL,
  description VARCHAR(255) NOT NULL,
  created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  created_by  BIGINT       NULL,
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by  BIGINT       NULL,
  version     INT          NOT NULL DEFAULT 0,
  CONSTRAINT pk_roles PRIMARY KEY (id),
  CONSTRAINT uk_roles_code UNIQUE (code)
);

CREATE TABLE permissions (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  code        VARCHAR(64)  NOT NULL,
  group_name  VARCHAR(60)  NOT NULL,
  description VARCHAR(255) NOT NULL,
  created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  created_by  BIGINT       NULL,
  updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_by  BIGINT       NULL,
  CONSTRAINT pk_permissions PRIMARY KEY (id),
  CONSTRAINT uk_permissions_code UNIQUE (code)
);

CREATE TABLE role_permissions (
  role_id       BIGINT      NOT NULL,
  permission_id BIGINT      NOT NULL,
  created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  created_by    BIGINT      NULL,
  CONSTRAINT pk_role_permissions PRIMARY KEY (role_id, permission_id),
  CONSTRAINT fk_role_permissions_role_id FOREIGN KEY (role_id) REFERENCES roles (id),
  CONSTRAINT fk_role_permissions_permission_id FOREIGN KEY (permission_id) REFERENCES permissions (id)
);
CREATE INDEX ix_role_permissions_permission_id ON role_permissions (permission_id);

INSERT INTO roles (code, name, description) VALUES
  ('SUPER_ADMIN', 'Super Admin', 'Full access to all modules, discount approval above 10%, audit logs, reports and user accounts.'),
  ('ADMIN', 'Admin', 'Hospital administrator: keeps the Lab Test Master (tests, prices, normal ranges, kits), sees lab work, bills and the audit log. No billing, no cash.'),
  ('RECEPTION', 'Reception', 'Front office: patient registration and registration fee, OP visits, tokens and consultation fee, IP admission with the initial deposit, own cash counter.'),
  ('PHARMACY_STAFF', 'Pharmacy', 'Pharmacy stock and sales billing: bills, returns, daily stock count and day closing.'),
  ('STORE_INCHARGE', 'Store', 'Central store: supplier receipts, Store → Pharmacy transfers, lab supplies to the lab, stock corrections and masters.'),
  ('LAB', 'Lab', 'Lab worklist: sample collection, results, report verification and printing; lab stock — request from store, receive, open packs, QC use and counts. No cash handling.'),
  ('MRD', 'MRD', 'Medical records, ICD-10 coding, discharge summaries and record retrieval.'),
  ('SERVICE_COUNTER', 'Service Counter', 'ECG, injection, nebulization and other services — performed only after billing or approved credit.'),
  ('DOCTOR', 'Doctor', 'Consultant: own OP queue, consultation and prescription, IP rounds, discharge and discharge summary.'),
  ('NURSE', 'Nurse', 'Vitals, nursing notes, ward medicine indents, bed transfers and housekeeping, nursing clearance.'),
  ('BILLING', 'Billing', 'Billing desk: OP test and service payments, walk-in service bills, additional deposits, IP interim and final bills, refunds, insurance/TPA and cash closing.');

INSERT INTO permissions (code, group_name, description) VALUES
  ('adjustment.approve', 'Store', 'Approve corrections / high-value ones'),
  ('adjustment.approve.exceptional', 'Store', 'Approve corrections / high-value ones'),
  ('adjustment.request', 'Store', 'See / raise corrections'),
  ('adjustment.view', 'Store', 'See / raise corrections'),
  ('alerts.all', 'Platform', 'See own-area alerts / all alerts'),
  ('alerts.view', 'Platform', 'See own-area alerts / all alerts'),
  ('approvals.view', 'Platform', 'Open the Approvals inbox'),
  ('audit.view', 'Platform', 'Read the audit log'),
  ('batch.manage', 'Store', 'Quarantine, release, expired write-off, supplier return'),
  ('batch.view', 'Store', 'See stock, batches, ledger, items, suppliers, receipts'),
  ('bed.manage', 'OP / IP / clinical', 'Reserve, block, mark bed ready'),
  ('billing.view', 'Billing and cash', 'Billing dashboard, desk, register'),
  ('billing.walkin', 'Billing and cash', 'Walk-in service bills'),
  ('catalog.manage', 'Platform', 'Hospital Setup: service categories, other services and prices, messaging'),
  ('clinical.masters', 'OP / IP / clinical', 'Doctors, beds, tariff, OP/IP rules, payers'),
  ('credit.approve', 'Billing and cash', 'Approve credit, review emergency credit'),
  ('dashboard.view', 'Platform', 'Stock Insights'),
  ('discount.approve', 'Billing and cash', 'Ask / approve a discount above the limit'),
  ('discount.request', 'Billing and cash', 'Ask / approve a discount above the limit'),
  ('grn.approve.exceptional', 'Store', 'Approve receipts with exceptions (Owner)'),
  ('grn.create', 'Store', 'Receipts'),
  ('grn.post', 'Store', 'Receipts'),
  ('grn.reject', 'Store', 'Receipts'),
  ('grn.verify', 'Store', 'Receipts'),
  ('grn.view', 'Store', 'See stock, batches, ledger, items, suppliers, receipts'),
  ('hbill.cancel', 'Billing and cash', 'Ask to cancel / approve cancellation'),
  ('hbill.cancel.request', 'Billing and cash', 'Ask to cancel / approve cancellation'),
  ('hbill.collect', 'Billing and cash', 'Hospital bill create / see / collect balance'),
  ('hbill.create', 'Billing and cash', 'Hospital bill create / see / collect balance'),
  ('hbill.view', 'Billing and cash', 'Hospital bill create / see / collect balance'),
  ('hospital.approve', 'Billing and cash', 'Billing approvals (discounts, OP refunds)'),
  ('hospital.closing', 'Billing and cash', 'Close own hospital counter / verify closings'),
  ('hospital.closing.verify', 'Billing and cash', 'Close own hospital counter / verify closings'),
  ('inventory.view', 'Store', 'See stock, batches, ledger, items, suppliers, receipts'),
  ('ip.admit', 'OP / IP / clinical', 'Admit'),
  ('ip.bill.final', 'OP / IP / clinical', 'Interim bills / final bill and settlement'),
  ('ip.bill.interim', 'OP / IP / clinical', 'Interim bills / final bill and settlement'),
  ('ip.charge', 'OP / IP / clinical', 'Post / reverse IP charges'),
  ('ip.clear.nursing', 'OP / IP / clinical', 'Discharge clearances'),
  ('ip.clear.pharmacy', 'OP / IP / clinical', 'Discharge clearances'),
  ('ip.deposit', 'OP / IP / clinical', 'Collect deposits'),
  ('ip.discharge.initiate', 'OP / IP / clinical', 'Start discharge'),
  ('ip.indent.issue', 'OP / IP / clinical', 'See / raise / issue ward indents'),
  ('ip.indent.raise', 'OP / IP / clinical', 'See / raise / issue ward indents'),
  ('ip.indents', 'OP / IP / clinical', 'See / raise / issue ward indents'),
  ('ip.nursing', 'OP / IP / clinical', 'Vitals and nursing notes'),
  ('ip.round', 'OP / IP / clinical', 'Doctor round notes (posts visit charge)'),
  ('ip.summary', 'OP / IP / clinical', 'Write the discharge summary'),
  ('ip.tpa', 'OP / IP / clinical', 'Insurance / TPA desk'),
  ('ip.transfer', 'OP / IP / clinical', 'Bed transfer'),
  ('ip.view', 'OP / IP / clinical', 'Bed board, IP list, folio'),
  ('lab.deliver', 'Lab and MRD', 'Send reports, hand over'),
  ('lab.kits', 'Lab and MRD', 'Lab stock'),
  ('lab.order.ip', 'Lab and MRD', 'Ward lab order'),
  ('lab.verify', 'Lab and MRD', 'Verify and release (only if the user is also an authorised signatory)'),
  ('lab.view', 'Lab and MRD', 'SID pages, reports, report desk'),
  ('lab.work', 'Lab and MRD', 'Call, collect, receive, reject, enter results'),
  ('labels.print', 'Store', 'Barcode labels'),
  ('labstock.issue', 'Store', 'Store → Lab'),
  ('labtest.manage', 'Lab and MRD', 'Lab Test Master read / edit'),
  ('labtest.view', 'Lab and MRD', 'Lab Test Master read / edit'),
  ('management.view', 'Platform', 'Management dashboard, services reconciliation'),
  ('medicine.manage', 'Store', 'Item and supplier masters'),
  ('medicine.view', 'Store', 'See stock, batches, ledger, items, suppliers, receipts'),
  ('messaging.manage', 'Platform', 'Messaging templates and provider'),
  ('movement.view', 'Store', 'See stock, batches, ledger, items, suppliers, receipts'),
  ('mrd.manage', 'Lab and MRD', 'Records / change / finalise discharge summaries'),
  ('mrd.review', 'Lab and MRD', 'Records / change / finalise discharge summaries'),
  ('mrd.view', 'Lab and MRD', 'Records / change / finalise discharge summaries'),
  ('network.manage', 'Platform', 'Edit allowed IP addresses and workstations'),
  ('op.bill', 'OP / IP / clinical', 'Collect OP test/service bills'),
  ('op.cancel', 'OP / IP / clinical', 'Cancel a waiting visit'),
  ('op.consult', 'OP / IP / clinical', 'Case sheet, prescription, investigations, complete, advise admission'),
  ('op.register', 'OP / IP / clinical', 'New OP visit (+ fees)'),
  ('op.view', 'OP / IP / clinical', 'OP desk, queue, register, visit, display'),
  ('op.vitals', 'OP / IP / clinical', 'Vitals Queue'),
  ('orders.view', 'Services and packages', 'Service and lab order lists'),
  ('package.manage', 'Services and packages', 'See / sell / edit packages'),
  ('package.sell', 'Services and packages', 'See / sell / edit packages'),
  ('package.view', 'Services and packages', 'See / sell / edit packages'),
  ('patient.edit', 'Patients', 'Edit patient details'),
  ('patient.register', 'Patients', 'Register a patient'),
  ('patient.view', 'Patients', 'Search and open patients'),
  ('pharmacy.batch.override', 'Pharmacy', 'Pick a non-FEFO batch'),
  ('pharmacy.bill', 'Pharmacy', 'Sell, see bills, collect a balance'),
  ('pharmacy.cancel', 'Pharmacy', 'Cancellation'),
  ('pharmacy.cancel.request', 'Pharmacy', 'Cancellation'),
  ('pharmacy.closing', 'Pharmacy', 'Counter closing'),
  ('pharmacy.closing.all', 'Pharmacy', 'Counter closing'),
  ('pharmacy.closing.correct', 'Pharmacy', 'Counter closing'),
  ('pharmacy.closing.report', 'Pharmacy', 'Counter closing'),
  ('pharmacy.closing.verify', 'Pharmacy', 'Counter closing'),
  ('pharmacy.dashboard', 'Pharmacy', 'Sales Insights'),
  ('pharmacy.discount.owner', 'Pharmacy', 'Authorise any % at the counter with own login'),
  ('pharmacy.history', 'Pharmacy', 'Sell, see bills, collect a balance'),
  ('pharmacy.payment.collect', 'Pharmacy', 'Sell, see bills, collect a balance'),
  ('pharmacy.refund.exceptional', 'Pharmacy', 'Returns'),
  ('pharmacy.return.approve', 'Pharmacy', 'Returns'),
  ('pharmacy.return.request', 'Pharmacy', 'Returns'),
  ('referral.manage', 'Lab and MRD', 'Referral doctors'),
  ('reports.view', 'Platform', 'Reports page (Owner only)'),
  ('service.request', 'Services and packages', 'Record a doctor''s advice before billing'),
  ('service.work', 'Services and packages', 'Mark a service done'),
  ('settings.manage', 'Platform', 'Change hospital settings'),
  ('shift.own', 'Billing and cash', 'Run own shift / shift register and verify'),
  ('shift.report', 'Billing and cash', 'Run own shift / shift register and verify'),
  ('stock.issue', 'Store', 'Store gives to places / a place asks'),
  ('stock.request', 'Store', 'Store gives to places / a place asks'),
  ('stockcount.do', 'Pharmacy', 'Daily stock count'),
  ('stockcount.review', 'Pharmacy', 'Daily stock count'),
  ('store.transfer', 'Store', 'Store → Pharmacy, Store Stock, Store Log'),
  ('supplier.manage', 'Store', 'Item and supplier masters'),
  ('supplier.view', 'Store', 'See stock, batches, ledger, items, suppliers, receipts'),
  ('users.manage', 'Platform', 'Create users, set roles, reset passwords, lock/unlock, mark lab signatory');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('adjustment.approve', 'adjustment.approve.exceptional', 'adjustment.request', 'adjustment.view', 'alerts.all', 'alerts.view', 'approvals.view', 'audit.view', 'batch.manage', 'batch.view', 'bed.manage', 'billing.view', 'billing.walkin', 'catalog.manage', 'clinical.masters', 'credit.approve', 'dashboard.view', 'discount.approve', 'discount.request', 'grn.approve.exceptional', 'grn.create', 'grn.post', 'grn.reject', 'grn.verify', 'grn.view', 'hbill.cancel', 'hbill.cancel.request', 'hbill.collect', 'hbill.create', 'hbill.view', 'hospital.approve', 'hospital.closing', 'hospital.closing.verify', 'inventory.view', 'ip.admit', 'ip.bill.final', 'ip.bill.interim', 'ip.charge', 'ip.clear.nursing', 'ip.clear.pharmacy', 'ip.deposit', 'ip.discharge.initiate', 'ip.indent.issue', 'ip.indent.raise', 'ip.indents', 'ip.nursing', 'ip.round', 'ip.summary', 'ip.tpa', 'ip.transfer', 'ip.view', 'lab.deliver', 'lab.kits', 'lab.order.ip', 'lab.verify', 'lab.view', 'lab.work', 'labels.print', 'labstock.issue', 'labtest.manage', 'labtest.view', 'management.view', 'medicine.manage', 'medicine.view', 'messaging.manage', 'movement.view', 'mrd.manage', 'mrd.review', 'mrd.view', 'network.manage', 'op.bill', 'op.cancel', 'op.consult', 'op.register', 'op.view', 'op.vitals', 'orders.view', 'package.manage', 'package.sell', 'package.view', 'patient.edit', 'patient.register', 'patient.view', 'pharmacy.batch.override', 'pharmacy.bill', 'pharmacy.cancel', 'pharmacy.cancel.request', 'pharmacy.closing', 'pharmacy.closing.all', 'pharmacy.closing.correct', 'pharmacy.closing.report', 'pharmacy.closing.verify', 'pharmacy.dashboard', 'pharmacy.discount.owner', 'pharmacy.history', 'pharmacy.payment.collect', 'pharmacy.refund.exceptional', 'pharmacy.return.approve', 'pharmacy.return.request', 'referral.manage', 'reports.view', 'service.request', 'service.work', 'settings.manage', 'shift.own', 'shift.report', 'stock.issue', 'stock.request', 'stockcount.do', 'stockcount.review', 'store.transfer', 'supplier.manage', 'supplier.view', 'users.manage')
WHERE r.code = 'SUPER_ADMIN';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('adjustment.approve', 'adjustment.approve.exceptional', 'adjustment.view', 'alerts.view', 'approvals.view', 'audit.view', 'discount.approve', 'hbill.view', 'lab.kits', 'lab.view', 'labtest.manage', 'labtest.view', 'orders.view', 'package.view', 'patient.view', 'pharmacy.batch.override', 'pharmacy.cancel', 'pharmacy.closing.all', 'pharmacy.closing.correct', 'pharmacy.closing.report', 'pharmacy.closing.verify', 'pharmacy.discount.owner', 'pharmacy.history', 'pharmacy.refund.exceptional', 'pharmacy.return.approve', 'stock.request', 'stockcount.review')
WHERE r.code = 'ADMIN';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('alerts.view', 'bed.manage', 'discount.request', 'hbill.cancel.request', 'hbill.collect', 'hbill.create', 'hbill.view', 'hospital.closing', 'ip.admit', 'ip.transfer', 'ip.view', 'lab.deliver', 'lab.view', 'labtest.view', 'op.cancel', 'op.register', 'op.view', 'orders.view', 'package.sell', 'package.view', 'patient.edit', 'patient.register', 'patient.view', 'referral.manage', 'shift.own', 'stock.request')
WHERE r.code = 'RECEPTION';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('adjustment.request', 'adjustment.view', 'alerts.view', 'batch.view', 'dashboard.view', 'discount.request', 'inventory.view', 'ip.clear.pharmacy', 'ip.indent.issue', 'ip.indents', 'ip.view', 'labels.print', 'medicine.view', 'movement.view', 'patient.register', 'patient.view', 'pharmacy.bill', 'pharmacy.cancel.request', 'pharmacy.closing', 'pharmacy.dashboard', 'pharmacy.history', 'pharmacy.payment.collect', 'pharmacy.return.request', 'shift.own', 'stock.request', 'stockcount.do', 'supplier.view')
WHERE r.code = 'PHARMACY_STAFF';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('adjustment.request', 'adjustment.view', 'alerts.view', 'approvals.view', 'batch.manage', 'batch.view', 'dashboard.view', 'grn.create', 'grn.post', 'grn.reject', 'grn.verify', 'grn.view', 'inventory.view', 'labels.print', 'labstock.issue', 'medicine.manage', 'medicine.view', 'movement.view', 'stock.issue', 'stock.request', 'store.transfer', 'supplier.manage', 'supplier.view')
WHERE r.code = 'STORE_INCHARGE';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('alerts.view', 'lab.deliver', 'lab.kits', 'lab.order.ip', 'lab.verify', 'lab.view', 'lab.work', 'labtest.view', 'orders.view', 'patient.view', 'service.request', 'stock.request')
WHERE r.code = 'LAB';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('alerts.view', 'lab.view', 'labtest.view', 'mrd.manage', 'mrd.view', 'orders.view', 'patient.view', 'stock.request')
WHERE r.code = 'MRD';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('alerts.view', 'lab.order.ip', 'orders.view', 'patient.view', 'service.request', 'service.work', 'stock.request')
WHERE r.code = 'SERVICE_COUNTER';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('alerts.view', 'ip.discharge.initiate', 'ip.round', 'ip.summary', 'ip.view', 'lab.order.ip', 'op.consult', 'op.view', 'patient.view')
WHERE r.code = 'DOCTOR';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('alerts.view', 'bed.manage', 'ip.charge', 'ip.clear.nursing', 'ip.indent.raise', 'ip.indents', 'ip.nursing', 'ip.transfer', 'ip.view', 'lab.order.ip', 'op.view', 'op.vitals', 'patient.view', 'stock.request')
WHERE r.code = 'NURSE';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN ('alerts.view', 'billing.view', 'billing.walkin', 'hospital.closing', 'ip.bill.final', 'ip.bill.interim', 'ip.charge', 'ip.deposit', 'ip.tpa', 'ip.view', 'op.bill', 'op.view', 'patient.view', 'stock.request')
WHERE r.code = 'BILLING';
