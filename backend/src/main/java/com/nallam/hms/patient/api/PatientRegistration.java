package com.nallam.hms.patient.api;

/**
 * Registration for the common boxes, which take the one-time fee in the same transaction (K04 §3).
 * Both methods join the caller's transaction, so the patient, the receipt and their audit lines are
 * saved together or not at all.
 */
public interface PatientRegistration {

  /**
   * Registers as {@code POST /patients} does (duplicate check, Patient ID, audit). The fee status
   * is DUE when a registration fee is set, else NOT_APPLICABLE.
   */
  PatientRef registerPatient(PatientInput input, boolean differentPerson);

  /** DUE → PAID; false when no fee is due (never set when registered, or already paid). */
  boolean markRegistrationFeePaid(long patientId);
}
