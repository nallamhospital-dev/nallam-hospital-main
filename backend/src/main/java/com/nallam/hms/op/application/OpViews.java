package com.nallam.hms.op.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** What the OP screens read. */
public final class OpViews {

  private OpViews() {}

  public record DoctorOption(
      long id,
      String name,
      String qualification,
      String departmentName,
      String room,
      BigDecimal newFee,
      BigDecimal revisitFee,
      boolean availableToday,
      String hoursToday,
      long waiting) {}

  public record FeePreview(
      String visitType, BigDecimal fee, String registrationFeeStatus, String note) {}

  /** {@code feeStatus}: FREE (no fee), PAID, or PENDING (not in the queue yet). */
  public record Visit(
      long id,
      LocalDate businessDate,
      String token,
      long patientId,
      String uhid,
      String patientName,
      String gender,
      /** As people say it: "34y", "8 months", "12 days". */
      String age,
      String mobile,
      String allergies,
      long doctorId,
      String doctorName,
      String departmentName,
      String room,
      String visitType,
      boolean emergency,
      BigDecimal fee,
      Long billId,
      String billNo,
      String feeStatus,
      String status,
      int skips,
      Map<String, String> vitals,
      LocalDateTime createdAt,
      LocalDateTime calledAt,
      LocalDateTime completedAt,
      String cancelReason,
      String admitReason) {}

  public record DoctorDay(
      long doctorId,
      String doctorName,
      String departmentName,
      String room,
      long waiting,
      long feePending,
      long seen,
      String nowServing) {}

  public record Desk(LocalDate date, List<DoctorDay> doctors, List<Visit> visits) {}

  public record Page(List<Visit> rows, long total, int page, int size) {}

  public record RxLine(
      int lineNo,
      long itemId,
      String itemName,
      String dose,
      String frequency,
      int days,
      String instructions,
      BigDecimal qty) {}

  public record TestLine(int lineNo, long tariffId, String name) {}

  public record CaseSheet(
      String complaints,
      String history,
      String examination,
      String diagnosis,
      String advice,
      LocalDate followUpDate,
      boolean locked,
      List<RxLine> prescription,
      List<TestLine> tests,
      String testBillNo) {}

  public record Visited(long patients) {}

  public record Detail(Visit visit, CaseSheet caseSheet, List<Visit> pastVisits) {}

  public record DisplayDoctor(
      String doctorName, String room, String nowServing, String nowName, List<String> next) {}

  public record Option(long id, String code, String name, String hint) {}
}
