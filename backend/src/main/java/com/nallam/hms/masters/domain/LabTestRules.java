package com.nallam.hms.masters.domain;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** What a lab test must look like and what changed between two versions (07-lab.md L-1 … L-7). */
public final class LabTestRules {

  public static final Set<String> CONTAINERS = Set.of("EDTA", "PLAIN", "FLUORIDE", "URINE");
  private static final Set<String> NOTIFIABLE = Set.of("TB", "IDSP");
  private static final Pattern CODE = Pattern.compile("^[A-Z0-9][A-Z0-9-]{1,11}$");
  private static final BigDecimal MAX_VALUE = new BigDecimal("1000000000");
  private static final int MAX_ROWS = 60;
  private static final int MAX_RANGES = 20;
  private static final int MAX_AGE_DAYS = 150 * 365;

  /** {@code pregnant}: the range is only for pregnant women. */
  public record Range(
      String label,
      String sex,
      int ageFromDays,
      Integer ageToDays,
      boolean pregnant,
      BigDecimal low,
      BigDecimal high,
      BigDecimal critLow,
      BigDecimal critHigh) {}

  /** One result row; kind NUM has limits, kind TEXT has the expected normal result. */
  public record Parameter(
      String name,
      String kind,
      String unit,
      BigDecimal low,
      BigDecimal high,
      BigDecimal critLow,
      BigDecimal critHigh,
      String expected,
      List<Range> ranges) {

    public Parameter {
      ranges = ranges == null ? List.of() : List.copyOf(ranges);
    }
  }

  public record Test(
      String code,
      String name,
      BigDecimal price,
      String department,
      String sampleType,
      String container,
      int tatHours,
      String method,
      String note,
      boolean rxRequired,
      boolean consentRequired,
      boolean confidential,
      String notifiable,
      List<Parameter> parameters) {

    public Test {
      parameters = parameters == null ? List.of() : List.copyOf(parameters);
    }
  }

  private LabTestRules() {}

  /** The test tidied for storage; fails with the first problem in plain words. */
  public static Test clean(Test in) {
    Test t =
        new Test(
            MasterRules.code(in.code()),
            MasterRules.text(in.name()),
            in.price(),
            MasterRules.text(in.department()),
            MasterRules.text(in.sampleType()),
            in.container(),
            in.tatHours(),
            MasterRules.text(in.method()),
            MasterRules.text(in.note()),
            in.rxRequired(),
            in.consentRequired(),
            in.confidential(),
            MasterRules.text(in.notifiable()),
            in.parameters().stream().map(LabTestRules::clean).toList());
    check(t);
    return new Test(
        t.code(),
        t.name(),
        MasterRules.rate(t.price()),
        t.department(),
        t.sampleType(),
        t.container(),
        t.tatHours(),
        t.method(),
        t.note(),
        t.rxRequired(),
        t.consentRequired(),
        t.confidential(),
        t.notifiable(),
        t.parameters());
  }

  /** 12, 12.0 and 12.0000 are the same limit, whether typed or read back from the database. */
  public static BigDecimal number(BigDecimal v) {
    if (v == null) {
      return null;
    }
    BigDecimal s = v.stripTrailingZeros();
    return s.scale() < 0 ? s.setScale(0) : s;
  }

  private static Parameter clean(Parameter p) {
    boolean text = "TEXT".equals(p.kind());
    return new Parameter(
        MasterRules.text(p.name()),
        text ? "TEXT" : "NUM",
        MasterRules.text(p.unit()),
        text ? null : number(p.low()),
        text ? null : number(p.high()),
        text ? null : number(p.critLow()),
        text ? null : number(p.critHigh()),
        text ? MasterRules.text(p.expected()) : null,
        text
            ? List.of()
            : p.ranges().stream()
                .map(
                    r ->
                        new Range(
                            MasterRules.text(r.label()),
                            "M".equals(r.sex()) || "F".equals(r.sex()) ? r.sex() : "ANY",
                            r.ageFromDays(),
                            r.ageToDays(),
                            r.pregnant(),
                            number(r.low()),
                            number(r.high()),
                            number(r.critLow()),
                            number(r.critHigh())))
                .toList());
  }

  private static void check(Test t) {
    require(t.name() != null, "Enter the test name");
    require(CODE.matcher(t.code()).matches(), "Code: 2 to 12 letters, numbers or -, no spaces");
    if (MasterRules.reservedCode(t.code())) {
      throw new BusinessRuleException(MasterError.CODE_RESERVED);
    }
    require(t.price() != null && t.price().signum() >= 0, "Enter a price of ₹0 or more");
    require(t.department() != null, "Choose the department");
    require(t.sampleType() != null, "Choose the sample type");
    require(
        t.container() != null && CONTAINERS.contains(t.container()), "Choose the tube / container");
    require(t.tatHours() >= 1 && t.tatHours() <= 720, "Report ready in: enter 1 to 720 hours");
    require(
        t.notifiable() == null || NOTIFIABLE.contains(t.notifiable()),
        "Choose the notifiable disease from the list");
    require(!t.parameters().isEmpty(), "Add at least one result row");
    require(t.parameters().size() <= MAX_ROWS, "A test can have at most " + MAX_ROWS + " rows");
    Set<String> names = new HashSet<>();
    int no = 1;
    for (Parameter p : t.parameters()) {
      require(p.name() != null, "Result row " + no + ": enter its name");
      String at = "Result row " + no + " (" + p.name() + ")";
      require(names.add(p.name().toLowerCase(Locale.ROOT)), at + ": the name is repeated");
      if ("TEXT".equals(p.kind())) {
        require(p.expected() != null, at + ": enter the normal result, for example Negative");
      } else {
        limits(at, "normal ", p.low(), p.high(), p.critLow(), p.critHigh());
        ranges(at, p.ranges());
      }
      no++;
    }
  }

  private static void ranges(String at, List<Range> ranges) {
    require(ranges.size() <= MAX_RANGES, at + ": at most " + MAX_RANGES + " ranges");
    for (int i = 0; i < ranges.size(); i++) {
      Range r = ranges.get(i);
      require(r.label() != null, at + ": give every range a name, for example Child 1–12 y");
      String n = at + ", range " + r.label();
      limits(n, "", r.low(), r.high(), r.critLow(), r.critHigh());
      require(
          r.ageFromDays() >= 0
              && r.ageFromDays() <= MAX_AGE_DAYS
              && (r.ageToDays() == null || r.ageToDays() <= MAX_AGE_DAYS),
          n + ": the age is not possible");
      require(
          r.ageToDays() == null || r.ageFromDays() <= r.ageToDays(),
          n + ": the age from is after the age to");
      require(!r.pregnant() || !"M".equals(r.sex()), n + ": a pregnancy range cannot be for men");
      for (Range o : ranges.subList(0, i)) {
        require(
            !overlap(r, o), at + ": ranges " + o.label() + " and " + r.label() + " overlap in age");
      }
    }
  }

  private static boolean overlap(Range a, Range b) {
    int aTo = a.ageToDays() == null ? Integer.MAX_VALUE : a.ageToDays();
    int bTo = b.ageToDays() == null ? Integer.MAX_VALUE : b.ageToDays();
    return a.sex().equals(b.sex())
        && a.pregnant() == b.pregnant()
        && a.ageFromDays() <= bTo
        && b.ageFromDays() <= aTo;
  }

  private static void limits(
      String at, String kind, BigDecimal low, BigDecimal high, BigDecimal cLow, BigDecimal cHigh) {
    require(low != null && high != null, at + ": enter both " + kind + "low and " + kind + "high");
    for (BigDecimal v : new BigDecimal[] {low, high, cLow, cHigh}) {
      require(
          v == null || v.abs().compareTo(MAX_VALUE) < 0 && v.scale() <= 4,
          at + ": a limit can have at most four decimals");
    }
    require(low.compareTo(high) <= 0, at + ": " + kind + "low is more than " + kind + "high");
    require(
        cLow == null || cLow.compareTo(low) < 0,
        at + ": critical low must be below the " + kind + "low");
    require(
        cHigh == null || cHigh.compareTo(high) > 0,
        at + ": critical high must be above the " + kind + "high");
  }

  private static void require(boolean ok, String problem) {
    if (!ok) {
      throw new BusinessRuleException(MasterError.LAB_TEST, problem);
    }
  }

  /** The differences in words, for the history and the audit line; empty when nothing changed. */
  public static List<String> changes(Test a, Test b) {
    List<String> out = new ArrayList<>();
    diff(out, "Name", a.name(), b.name());
    diff(out, "Code", a.code(), b.code());
    diff(out, "Price ₹", plain(a.price()), plain(b.price()));
    diff(out, "Department", a.department(), b.department());
    diff(out, "Sample", a.sampleType(), b.sampleType());
    diff(out, "Tube", a.container(), b.container());
    diff(out, "Report ready in (h)", a.tatHours(), b.tatHours());
    diff(out, "Prescription needed", yes(a.rxRequired()), yes(b.rxRequired()));
    diff(out, "Consent needed", yes(a.consentRequired()), yes(b.consentRequired()));
    diff(out, "Confidential", yes(a.confidential()), yes(b.confidential()));
    diff(out, "Notifiable disease", a.notifiable(), b.notifiable());
    diff(out, "Method", a.method(), b.method());
    diff(out, "Report note", a.note(), b.note());
    Map<String, Parameter> before = byName(a);
    Map<String, Parameter> after = byName(b);
    after.forEach(
        (name, p) -> {
          Parameter old = before.get(name);
          if (old == null) {
            out.add("Result row added: " + name + " " + words(p));
          } else if (!old.equals(p)) {
            out.add(name + ": " + words(old) + " → " + words(p));
          }
        });
    before.keySet().stream()
        .filter(n -> !after.containsKey(n))
        .forEach(n -> out.add("Result row removed: " + n));
    if (out.isEmpty() && !List.copyOf(before.keySet()).equals(List.copyOf(after.keySet()))) {
      out.add("Order of the result rows changed");
    }
    return out;
  }

  private static Map<String, Parameter> byName(Test t) {
    Map<String, Parameter> out = new LinkedHashMap<>();
    t.parameters().forEach(p -> out.put(p.name(), p));
    return out;
  }

  private static void diff(List<String> out, String label, Object a, Object b) {
    if (!Objects.equals(a, b)) {
      out.add(label + ": " + (a == null ? "—" : a) + " → " + (b == null ? "—" : b));
    }
  }

  private static String yes(boolean v) {
    return v ? "Yes" : "No";
  }

  private static String plain(BigDecimal v) {
    return v == null ? "—" : number(v).toPlainString();
  }

  private static String words(Parameter p) {
    if ("TEXT".equals(p.kind())) {
      return p.expected() + (p.unit() == null ? "" : " " + p.unit());
    }
    StringBuilder s = new StringBuilder(limits(p.low(), p.high(), p.critLow(), p.critHigh()));
    if (p.unit() != null) {
      s.append(' ').append(p.unit());
    }
    p.ranges()
        .forEach(
            r ->
                s.append("; ")
                    .append(r.label())
                    .append(" (")
                    .append(r.sex())
                    .append(", ")
                    .append(r.ageFromDays())
                    .append('–')
                    .append(r.ageToDays() == null ? "" : r.ageToDays())
                    .append(" days")
                    .append(r.pregnant() ? ", pregnant" : "")
                    .append(") ")
                    .append(limits(r.low(), r.high(), r.critLow(), r.critHigh())));
    return s.toString();
  }

  private static String limits(BigDecimal low, BigDecimal high, BigDecimal cLow, BigDecimal cHigh) {
    String s = low.toPlainString() + "–" + high.toPlainString();
    return cLow == null && cHigh == null
        ? s
        : s + " (critical " + plain(cLow) + " / " + plain(cHigh) + ")";
  }
}
