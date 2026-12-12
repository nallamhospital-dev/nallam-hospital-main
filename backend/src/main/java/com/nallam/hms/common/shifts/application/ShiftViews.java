package com.nallam.hms.common.shifts.application;

import com.nallam.hms.common.payments.api.PaymentKind;
import com.nallam.hms.common.payments.api.PaymentMode;
import com.nallam.hms.common.payments.api.PaymentSource;
import com.nallam.hms.common.shifts.api.Counter;
import com.nallam.hms.common.shifts.domain.ShiftStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** What the shift screens show; never the stored rows themselves. */
public final class ShiftViews {

  private ShiftViews() {}

  public record Row(
      long id,
      String shiftNo,
      long userId,
      String userName,
      Counter counter,
      String slotName,
      LocalDate businessDate,
      LocalDateTime startedAt,
      LocalDateTime closedAt,
      BigDecimal openingFloat,
      BigDecimal expectedCash,
      BigDecimal countedCash,
      BigDecimal difference,
      Long handoverToId,
      String handoverToName,
      BigDecimal handoverAmount,
      LocalDateTime handoverAcceptedAt,
      ShiftStatus status,
      String verifiedByName,
      int version) {}

  public record ModeTotal(PaymentMode mode, BigDecimal in, BigDecimal out, BigDecimal net) {}

  /** K13 §2 shift summary, always worked out again from the payment rows (K13 §5). */
  public record Summary(
      List<ModeTotal> byMode,
      BigDecimal collected,
      BigDecimal refunded,
      BigDecimal online,
      BigDecimal expectedCash,
      int payments,
      int refunds) {}

  public record Transaction(
      LocalDateTime at,
      String receiptNo,
      PaymentSource source,
      PaymentKind kind,
      PaymentMode mode,
      BigDecimal amount,
      String reference,
      String userName) {}

  public record Report(
      Row shift,
      String closeNote,
      String handoverNote,
      Map<Integer, Integer> openingCount,
      Map<Integer, Integer> closingCount,
      Summary summary,
      List<Transaction> transactions,
      boolean canVerify) {}

  public record Handover(Row shift, Map<Integer, Integer> count) {}

  public record Person(long id, String name) {}

  public record Slot(String name, int startHour, int endHour) {}

  public record Setup(
      List<Slot> slots,
      String currentSlot,
      List<Integer> denominations,
      BigDecimal defaultFloat,
      BigDecimal tolerance,
      BigDecimal suggestedFloat,
      String suggestedFrom,
      List<Person> handoverTo) {}

  /** Everything My Shift needs in one call. */
  public record Current(Report shift, Handover pendingHandover, Setup setup) {}

  public record Register(
      List<Row> rows,
      int open,
      int handoverPending,
      BigDecimal shortLastWeek,
      int shortShiftsLastWeek,
      int outsideCount,
      BigDecimal outsideAmount) {}
}
