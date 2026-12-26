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
}
