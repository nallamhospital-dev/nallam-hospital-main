package com.nallam.hms.common.bills.application;

import com.nallam.hms.common.bills.api.BillKind;
import com.nallam.hms.common.bills.domain.BillStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** What the bill screens and printouts read. */
public final class BillViews {

  private BillViews() {}

  public record Patient(
      long id, String uhid, String name, String gender, String age, String mobile) {}

  public record Line(
      int lineNo,
      String code,
      String name,
      String group,
      BigDecimal qty,
      BigDecimal rate,
      BigDecimal amount) {}

  public record Payment(
      String receiptNo,
      String kind,
      String mode,
      BigDecimal amount,
      BigDecimal tendered,
      BigDecimal changeGiven,
      String reference,
      LocalDateTime at,
      String by) {}

  public record Bill(
      long id,
      String billNo,
      BillKind kind,
      Patient patient,
      String requestedBy,
      String outsideDoctor,
      List<Line> lines,
      BigDecimal gross,
      BigDecimal discount,
      String discountReason,
      BigDecimal net,
      BigDecimal roundOff,
      BigDecimal payable,
      BigDecimal paid,
      BigDecimal refunded,
      BigDecimal balance,
      BillStatus status,
      String cancelReason,
      String creditType,
      String creditReason,
      String creditStatus,
      List<Payment> payments,
      LocalDateTime createdAt,
      String createdBy,
      LocalDate businessDate,
      int version) {}

  public record Row(
      long id,
      String billNo,
      BillKind kind,
      String patientUhid,
      String patientName,
      String patientMobile,
      BigDecimal payable,
      BigDecimal paid,
      BigDecimal balance,
      BillStatus status,
      LocalDateTime createdAt,
      String createdBy) {}

  /** {@code billed} leaves out cancelled bills; {@code balance} is what is still to be paid. */
  public record PatientBills(long count, BigDecimal billed, BigDecimal balance, List<Row> latest) {}

  public record Page(List<Row> rows, long total, int page, int size) {}

  public record TariffOption(long id, String code, String name, String group, BigDecimal rate) {}
}
