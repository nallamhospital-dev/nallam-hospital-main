package com.nallam.hms.common.bills.api;

import com.nallam.hms.common.payments.api.PaymentService.Part;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

/**
 * Bills other modules raise (D-053): an OP consultation, or the tests a doctor advised. The bill
 * goes into the one bills table (D-044), is collected at the Billing Desk like any other, and takes
 * no discount (D-050). Runs in the caller's transaction.
 */
public interface BillService {

  /** A priced line; {@code tariffId} names the price-list row it came from. */
  record Line(
      long tariffId, String code, String name, String group, BigDecimal qty, BigDecimal rate) {}

  record NewBill(
      BillKind kind, long patientId, Long doctorId, List<Line> lines, List<Part> payment) {}

  /** {@code settled}: paid in full, so the patient may go ahead. */
  record BillRef(
      long id,
      String billNo,
      BigDecimal payable,
      BigDecimal paid,
      String status,
      boolean settled) {}

  BillRef create(NewBill bill);

  List<BillRef> byIds(Collection<Long> ids);
}
