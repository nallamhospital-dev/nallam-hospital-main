package com.nallam.hms.platform.api.security;

/**
 * Every permission code (K03), for {@code @PreAuthorize("hasAuthority(...)")}. Generated from
 * {@code src/main/resources/security/permissions.json}; PermissionsTest fails if they drift. Never
 * type a code as a free string.
 */
public final class Permissions {

  private Permissions() {}

  /** Approve corrections / high-value ones */
  public static final String ADJUSTMENT_APPROVE = "adjustment.approve";

  /** Approve corrections / high-value ones */
  public static final String ADJUSTMENT_APPROVE_EXCEPTIONAL = "adjustment.approve.exceptional";

  /** See / raise corrections */
  public static final String ADJUSTMENT_REQUEST = "adjustment.request";

  /** See / raise corrections */
  public static final String ADJUSTMENT_VIEW = "adjustment.view";

  /** See own-area alerts / all alerts */
  public static final String ALERTS_ALL = "alerts.all";

  /** See own-area alerts / all alerts */
  public static final String ALERTS_VIEW = "alerts.view";

  /** Open the Approvals inbox */
  public static final String APPROVALS_VIEW = "approvals.view";

  /** Read the audit log */
  public static final String AUDIT_VIEW = "audit.view";

  /** Quarantine, release, expired write-off, supplier return */
  public static final String BATCH_MANAGE = "batch.manage";

  /** See stock, batches, ledger, items, suppliers, receipts */
  public static final String BATCH_VIEW = "batch.view";

  /** Reserve, block, mark bed ready */
  public static final String BED_MANAGE = "bed.manage";

  /** Billing dashboard, desk, register */
  public static final String BILLING_VIEW = "billing.view";

  /** Walk-in service bills */
  public static final String BILLING_WALKIN = "billing.walkin";

  /** Hospital Setup: service categories, other services and prices, messaging */
  public static final String CATALOG_MANAGE = "catalog.manage";

  /** Doctors, beds, tariff, OP/IP rules, payers */
  public static final String CLINICAL_MASTERS = "clinical.masters";

  /** Approve credit, review emergency credit */
  public static final String CREDIT_APPROVE = "credit.approve";

  /** Stock Insights */
  public static final String DASHBOARD_VIEW = "dashboard.view";

  /** Ask / approve a discount above the limit */
  public static final String DISCOUNT_APPROVE = "discount.approve";

  /** Ask / approve a discount above the limit */
  public static final String DISCOUNT_REQUEST = "discount.request";

  /** Approve receipts with exceptions (Owner) */
  public static final String GRN_APPROVE_EXCEPTIONAL = "grn.approve.exceptional";

  /** Receipts */
  public static final String GRN_CREATE = "grn.create";

  /** Receipts */
  public static final String GRN_POST = "grn.post";

  /** Receipts */
  public static final String GRN_REJECT = "grn.reject";

  /** Receipts */
  public static final String GRN_VERIFY = "grn.verify";

  /** See stock, batches, ledger, items, suppliers, receipts */
  public static final String GRN_VIEW = "grn.view";

  /** Ask to cancel / approve cancellation */
  public static final String HBILL_CANCEL = "hbill.cancel";

  /** Ask to cancel / approve cancellation */
  public static final String HBILL_CANCEL_REQUEST = "hbill.cancel.request";

  /** Hospital bill create / see / collect balance */
  public static final String HBILL_COLLECT = "hbill.collect";

  /** Hospital bill create / see / collect balance */
  public static final String HBILL_CREATE = "hbill.create";

  /** Hospital bill create / see / collect balance */
  public static final String HBILL_VIEW = "hbill.view";

  /** Billing approvals (discounts, OP refunds) */
  public static final String HOSPITAL_APPROVE = "hospital.approve";

  /** Close own hospital counter / verify closings */
  public static final String HOSPITAL_CLOSING = "hospital.closing";

  /** Close own hospital counter / verify closings */
  public static final String HOSPITAL_CLOSING_VERIFY = "hospital.closing.verify";

  /** See stock, batches, ledger, items, suppliers, receipts */
  public static final String INVENTORY_VIEW = "inventory.view";

  /** Admit */
  public static final String IP_ADMIT = "ip.admit";

  /** Interim bills / final bill and settlement */
  public static final String IP_BILL_FINAL = "ip.bill.final";

  /** Interim bills / final bill and settlement */
  public static final String IP_BILL_INTERIM = "ip.bill.interim";

  /** Post / reverse IP charges */
  public static final String IP_CHARGE = "ip.charge";

  /** Discharge clearances */
  public static final String IP_CLEAR_NURSING = "ip.clear.nursing";

  /** Discharge clearances */
  public static final String IP_CLEAR_PHARMACY = "ip.clear.pharmacy";

  /** Collect deposits */
  public static final String IP_DEPOSIT = "ip.deposit";

  /** Start discharge */
  public static final String IP_DISCHARGE_INITIATE = "ip.discharge.initiate";

  /** See / raise / issue ward indents */
  public static final String IP_INDENT_ISSUE = "ip.indent.issue";

  /** See / raise / issue ward indents */
  public static final String IP_INDENT_RAISE = "ip.indent.raise";

  /** See / raise / issue ward indents */
  public static final String IP_INDENTS = "ip.indents";

  /** Vitals and nursing notes */
  public static final String IP_NURSING = "ip.nursing";

  /** Doctor round notes (posts visit charge) */
  public static final String IP_ROUND = "ip.round";

  /** Write the discharge summary */
  public static final String IP_SUMMARY = "ip.summary";

  /** Insurance / TPA desk */
  public static final String IP_TPA = "ip.tpa";

  /** Bed transfer */
  public static final String IP_TRANSFER = "ip.transfer";

  /** Bed board, IP list, folio */
  public static final String IP_VIEW = "ip.view";

  /** Send reports, hand over */
  public static final String LAB_DELIVER = "lab.deliver";

  /** Lab stock */
  public static final String LAB_KITS = "lab.kits";

  /** Ward lab order */
  public static final String LAB_ORDER_IP = "lab.order.ip";

  /** Verify and release (only if the user is also an authorised signatory) */
  public static final String LAB_VERIFY = "lab.verify";

  /** SID pages, reports, report desk */
  public static final String LAB_VIEW = "lab.view";

  /** Call, collect, receive, reject, enter results */
  public static final String LAB_WORK = "lab.work";

  /** Barcode labels */
  public static final String LABELS_PRINT = "labels.print";

  /** Store → Lab */
  public static final String LABSTOCK_ISSUE = "labstock.issue";

  /** Lab Test Master read / edit */
  public static final String LABTEST_MANAGE = "labtest.manage";

  /** Lab Test Master read / edit */
  public static final String LABTEST_VIEW = "labtest.view";

  /** Management dashboard, services reconciliation */
  public static final String MANAGEMENT_VIEW = "management.view";

  /** Item and supplier masters */
  public static final String MEDICINE_MANAGE = "medicine.manage";

  /** See stock, batches, ledger, items, suppliers, receipts */
  public static final String MEDICINE_VIEW = "medicine.view";

  /** Messaging templates and provider */
  public static final String MESSAGING_MANAGE = "messaging.manage";

  /** See stock, batches, ledger, items, suppliers, receipts */
  public static final String MOVEMENT_VIEW = "movement.view";

  /** Records / change / finalise discharge summaries */
  public static final String MRD_MANAGE = "mrd.manage";

  /** Records / change / finalise discharge summaries */
  public static final String MRD_REVIEW = "mrd.review";

  /** Records / change / finalise discharge summaries */
  public static final String MRD_VIEW = "mrd.view";

  /** Edit allowed IP addresses and workstations */
  public static final String NETWORK_MANAGE = "network.manage";

  /** Collect OP test/service bills */
  public static final String OP_BILL = "op.bill";

  /** Cancel a waiting visit */
  public static final String OP_CANCEL = "op.cancel";

  /** Case sheet, prescription, investigations, complete, advise admission */
  public static final String OP_CONSULT = "op.consult";

  /** New OP visit (+ fees) */
  public static final String OP_REGISTER = "op.register";

  /** OP desk, queue, register, visit, display */
  public static final String OP_VIEW = "op.view";

  /** Vitals Queue */
  public static final String OP_VITALS = "op.vitals";

  /** Service and lab order lists */
  public static final String ORDERS_VIEW = "orders.view";

  /** See / sell / edit packages */
  public static final String PACKAGE_MANAGE = "package.manage";

  /** See / sell / edit packages */
  public static final String PACKAGE_SELL = "package.sell";

  /** See / sell / edit packages */
  public static final String PACKAGE_VIEW = "package.view";

  /** Edit patient details */
  public static final String PATIENT_EDIT = "patient.edit";

  /** Register a patient */
  public static final String PATIENT_REGISTER = "patient.register";

  /** Search and open patients */
  public static final String PATIENT_VIEW = "patient.view";

  /** Pick a non-FEFO batch */
  public static final String PHARMACY_BATCH_OVERRIDE = "pharmacy.batch.override";

  /** Sell, see bills, collect a balance */
  public static final String PHARMACY_BILL = "pharmacy.bill";

  /** Cancellation */
  public static final String PHARMACY_CANCEL = "pharmacy.cancel";

  /** Cancellation */
  public static final String PHARMACY_CANCEL_REQUEST = "pharmacy.cancel.request";

  /** Counter closing */
  public static final String PHARMACY_CLOSING = "pharmacy.closing";

  /** Counter closing */
  public static final String PHARMACY_CLOSING_ALL = "pharmacy.closing.all";

  /** Counter closing */
  public static final String PHARMACY_CLOSING_CORRECT = "pharmacy.closing.correct";

  /** Counter closing */
  public static final String PHARMACY_CLOSING_REPORT = "pharmacy.closing.report";

  /** Counter closing */
  public static final String PHARMACY_CLOSING_VERIFY = "pharmacy.closing.verify";

  /** Sales Insights */
  public static final String PHARMACY_DASHBOARD = "pharmacy.dashboard";

  /** Authorise any % at the counter with own login */
  public static final String PHARMACY_DISCOUNT_OWNER = "pharmacy.discount.owner";

  /** Sell, see bills, collect a balance */
  public static final String PHARMACY_HISTORY = "pharmacy.history";

  /** Sell, see bills, collect a balance */
  public static final String PHARMACY_PAYMENT_COLLECT = "pharmacy.payment.collect";

  /** Returns */
  public static final String PHARMACY_REFUND_EXCEPTIONAL = "pharmacy.refund.exceptional";

  /** Returns */
  public static final String PHARMACY_RETURN_APPROVE = "pharmacy.return.approve";

  /** Returns */
  public static final String PHARMACY_RETURN_REQUEST = "pharmacy.return.request";

  /** Referral doctors */
  public static final String REFERRAL_MANAGE = "referral.manage";

  /** Reports page (Owner only) */
  public static final String REPORTS_VIEW = "reports.view";

  /** Create and edit roles and choose their responsibilities */
  public static final String ROLES_MANAGE = "roles.manage";

  /** Record a doctor's advice before billing */
  public static final String SERVICE_REQUEST = "service.request";

  /** Mark a service done */
  public static final String SERVICE_WORK = "service.work";

  /** Change hospital settings */
  public static final String SETTINGS_MANAGE = "settings.manage";

  /** Run own shift / shift register and verify */
  public static final String SHIFT_OWN = "shift.own";

  /** Run own shift / shift register and verify */
  public static final String SHIFT_REPORT = "shift.report";

  /** Store gives to places / a place asks */
  public static final String STOCK_ISSUE = "stock.issue";

  /** Store gives to places / a place asks */
  public static final String STOCK_REQUEST = "stock.request";

  /** Daily stock count */
  public static final String STOCKCOUNT_DO = "stockcount.do";

  /** Daily stock count */
  public static final String STOCKCOUNT_REVIEW = "stockcount.review";

  /** Store → Pharmacy, Store Stock, Store Log */
  public static final String STORE_TRANSFER = "store.transfer";

  /** Item and supplier masters */
  public static final String SUPPLIER_MANAGE = "supplier.manage";

  /** See stock, batches, ledger, items, suppliers, receipts */
  public static final String SUPPLIER_VIEW = "supplier.view";

  /** Create users, set roles, reset passwords, lock/unlock, mark lab signatory */
  public static final String USERS_MANAGE = "users.manage";
}
