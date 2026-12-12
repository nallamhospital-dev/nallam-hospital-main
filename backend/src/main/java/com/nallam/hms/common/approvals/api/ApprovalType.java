package com.nallam.hms.common.approvals.api;

/**
 * Everything that waits for a second person (K14 §1), with the responsibility that decides it. New
 * types are added at the end; a type is never renamed (it is stored).
 */
public enum ApprovalType {
  DISCOUNT("Discount above limit", "discount.approve"),
  HOSPITAL_DISCOUNT("Billing discount above limit", "hospital.approve"),
  OP_REFUND("OP refund", "hospital.approve"),
  CREDIT("Credit on a bill", "credit.approve"),
  HOSPITAL_BILL_CANCEL("Hospital bill cancellation", "hbill.cancel"),
  PHARMACY_RETURN("Pharmacy return / refund", "pharmacy.return.approve"),
  PHARMACY_BILL_CANCEL("Pharmacy bill cancellation", "pharmacy.return.approve"),
  NON_FEFO_BATCH("Batch out of expiry order", "pharmacy.return.approve"),
  STOCK_CORRECTION("Stock correction", "adjustment.approve"),
  GRN_EXCEPTION("Received stock with exceptions", "grn.approve.exceptional");

  private final String label;
  private final String decidedWith;

  ApprovalType(String label, String decidedWith) {
    this.label = label;
    this.decidedWith = decidedWith;
  }

  public String label() {
    return label;
  }

  /** The responsibility a person must hold to approve or reject this type. */
  public String decidedWith() {
    return decidedWith;
  }
}
