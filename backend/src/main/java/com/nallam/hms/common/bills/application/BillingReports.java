package com.nallam.hms.common.bills.application;

import com.nallam.hms.common.bills.domain.BillError;
import com.nallam.hms.common.bills.infrastructure.BillStore;
import com.nallam.hms.common.payments.infrastructure.PaymentStore;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Day closing and billing reports (K07 §11, K13 §1): read-only views over payments and bills, so
 * there is one cash process (D-043). The owner sees every cashier; a cashier sees only their own.
 */
@Service
public class BillingReports {

  static final int MAX_DAYS = 92;

  public record Amounts(BigDecimal in, BigDecimal out, BigDecimal net, long receipts) {}

  public record Line(String key, String label, Amounts amounts) {}

  public record Day(LocalDate day, Amounts total, List<Line> byMode) {}

  public record Report(
      LocalDate from,
      LocalDate to,
      boolean everyone,
      Amounts total,
      List<Line> byMode,
      List<Line> byCounter,
      List<Line> bySource,
      List<Line> byCashier,
      List<Day> byDay,
      BillStore.Summary bills) {}

  private static final Map<String, String> SOURCE =
      Map.of(
          "REG",
          "Registration fee",
          "OP",
          "OP",
          "IP",
          "Inpatient",
          "HB",
          "Hospital bills",
          "PHARMACY",
          "Pharmacy");
  private static final Map<String, String> MODE =
      Map.of("CASH", "Cash", "UPI", "UPI", "CARD", "Card", "OTHER", "Other");
  private static final Map<String, String> COUNTER =
      Map.of("MAIN", "Main Counter", "PHARMACY", "Pharmacy Counter");

  private final PaymentStore payments;
  private final BillStore bills;
  private final CurrentUser currentUser;
  private final UserNames userNames;

  BillingReports(
      PaymentStore payments, BillStore bills, CurrentUser currentUser, UserNames userNames) {
    this.payments = payments;
    this.bills = bills;
    this.currentUser = currentUser;
    this.userNames = userNames;
  }

  @Transactional(readOnly = true)
  public Report collections(LocalDate from, LocalDate to) {
    if (from == null
        || to == null
        || to.isBefore(from)
        || ChronoUnit.DAYS.between(from, to) > MAX_DAYS) {
      throw new BusinessRuleException(BillError.BAD_RANGE);
    }
    boolean everyone = currentUser.has("reports.view") || currentUser.has("shift.report");
    Long only = everyone ? null : currentUser.id();
    List<PaymentStore.Total> rows = payments.totals(from, to, only);
    Map<Long, String> names =
        rows.isEmpty()
            ? Map.of()
            : userNames.of(rows.stream().map(PaymentStore.Total::userId).distinct().toList());
    Map<LocalDate, List<PaymentStore.Total>> days =
        new TreeMap<>(rows.stream().collect(Collectors.groupingBy(PaymentStore.Total::day)));
    return new Report(
        from,
        to,
        everyone,
        sum(rows),
        group(rows, PaymentStore.Total::mode, MODE),
        group(rows, PaymentStore.Total::counter, COUNTER),
        group(rows, PaymentStore.Total::source, SOURCE),
        group(
            rows, t -> Long.toString(t.userId()), id -> names.getOrDefault(Long.parseLong(id), "")),
        days.entrySet().stream()
            .map(
                e ->
                    new Day(
                        e.getKey(),
                        sum(e.getValue()),
                        group(e.getValue(), PaymentStore.Total::mode, MODE)))
            .toList(),
        bills.summary(from, to, only));
  }

  private static List<Line> group(
      List<PaymentStore.Total> rows,
      Function<PaymentStore.Total, String> key,
      Map<String, String> labels) {
    return group(rows, key, k -> labels.getOrDefault(k, k));
  }

  private static List<Line> group(
      List<PaymentStore.Total> rows,
      Function<PaymentStore.Total, String> key,
      Function<String, String> label) {
    return new TreeMap<>(rows.stream().collect(Collectors.groupingBy(key)))
        .entrySet().stream()
            .map(e -> new Line(e.getKey(), label.apply(e.getKey()), sum(e.getValue())))
            .toList();
  }

  private static Amounts sum(List<PaymentStore.Total> rows) {
    BigDecimal in =
        rows.stream().map(PaymentStore.Total::in).reduce(BigDecimal.ZERO, BigDecimal::add);
    BigDecimal out =
        rows.stream().map(PaymentStore.Total::out).reduce(BigDecimal.ZERO, BigDecimal::add);
    return new Amounts(
        in, out, in.subtract(out), rows.stream().mapToLong(PaymentStore.Total::receipts).sum());
  }
}
