package com.nallam.hms.masters.api;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

/** Doctors with their department, room, OP fees and OP days, for the OP desk (K05 §2). */
public interface DoctorCatalog {

  /** {@code weekday}: 0 = Sunday … 6 = Saturday, as the doctor form stores it. */
  record Slot(int weekday, LocalTime start, LocalTime end) {}

  record DoctorRef(
      long id,
      Long userId,
      String name,
      String qualification,
      String registrationNo,
      long departmentId,
      String departmentCode,
      String departmentName,
      String room,
      long newFeeTariffId,
      BigDecimal newFee,
      long revisitFeeTariffId,
      BigDecimal revisitFee,
      boolean active,
      List<Slot> schedule) {}

  List<DoctorRef> doctors();

  Optional<DoctorRef> doctor(long id);

  Optional<DoctorRef> byUser(long userId);

  /** The doctor's own number, for messages about their patients; empty when not on record. */
  Optional<String> phone(long id);
}
