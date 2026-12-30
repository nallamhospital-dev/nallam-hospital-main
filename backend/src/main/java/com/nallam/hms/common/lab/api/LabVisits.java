package com.nallam.hms.common.lab.api;

import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Lab visits (docs/modules/07-lab.md §6): one SID per bill with lab tests. Every changing call
 * joins the bill's transaction, so a bill and its SID are saved together or not at all.
 */
public interface LabVisits {

  enum CameBy {
    DOCTOR,
    OUTSIDE,
    SELF
  }

  record Consent(String counsellor, boolean preTestDone, boolean signed) {}

  /** What the counter asked. {@code pregnant} null means not known. */
  record Request(
      Priority priority,
      String clinicalNotes,
      Long prescriptionFileId,
      Consent consent,
      Boolean pregnant) {}

  record Tube(String code, String container, String sampleType, List<String> tests) {}

  record Visit(
      long id,
      String sid,
      String token,
      CameBy cameBy,
      Priority priority,
      String clinicalNotes,
      boolean prescription,
      boolean consentNeeded,
      boolean consentGiven,
      Boolean pregnant,
      LocalDateTime reportDueAt,
      int reportKeepDays,
      String status,
      List<Tube> tubes) {}

  /** The rules a counter bill must meet before it is saved (B-5 … B-7, B-14). */
  void check(long patientId, CameBy cameBy, Request request, Collection<Long> labTariffIds);

  /**
   * Opens the visit for the lab tests already tied to the bill's lines; does nothing when the bill
   * has none.
   */
  void open(long billId, long patientId, CameBy cameBy, Long doctorId, Request request);

  /** The bill became an emergency, so its samples go first. */
  void makeStat(long billId);

  void cancel(long billId);

  Optional<Visit> ofBill(long billId);

  /** LR-18: a bill whose lab tests already have results cannot be cancelled. */
  boolean hasResults(long billId);
}
