package com.nallam.hms.masters.api;

import java.util.Collection;
import java.util.List;

/** The Lab Test list (docs/modules/07-lab.md), read-only for billing, OP, IP and the lab. */
public interface LabTestCatalog {

  /**
   * What billing and collection need to know about a test. {@code tariffId} is its price-list row.
   *
   * @param pregnancyRange its normal values differ in pregnancy, so billing asks
   */
  record LabTestRef(
      long tariffId,
      String name,
      String sampleType,
      String container,
      int tatHours,
      boolean rxRequired,
      boolean consentRequired,
      boolean confidential,
      boolean pregnancyRange) {}

  /** Only rows that have lab details; a missing id is not a lab test that can be done. */
  List<LabTestRef> byTariffIds(Collection<Long> tariffIds);

  /** An age / sex / pregnancy range of a numeric row; ages in days, both ends included. */
  record RangeRef(
      String label,
      String sex,
      int ageFromDays,
      Integer ageToDays,
      boolean pregnant,
      java.math.BigDecimal low,
      java.math.BigDecimal high,
      java.math.BigDecimal critLow,
      java.math.BigDecimal critHigh) {}

  /** One result row: kind NUM has limits, kind TEXT the expected normal result. */
  record ParameterRef(
      String name,
      String kind,
      String unit,
      java.math.BigDecimal low,
      java.math.BigDecimal high,
      java.math.BigDecimal critLow,
      java.math.BigDecimal critHigh,
      String expected,
      List<RangeRef> ranges) {}

  /** The report format of a test, as the lab enters and prints its results. */
  record Format(
      long tariffId,
      String code,
      String name,
      String department,
      String sampleType,
      String method,
      String note,
      boolean confidential,
      String notifiable,
      List<ParameterRef> parameters) {}

  /** Report formats of the given tests, whether offered or stopped (a billed test is finished). */
  List<Format> formats(Collection<Long> tariffIds);
}
