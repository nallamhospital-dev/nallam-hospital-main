package com.nallam.hms.patient.api;

/** The few facts a bill, visit or test needs about its patient; allergies are a safety alert. */
public record PatientRef(
    long id,
    String uhid,
    String fullName,
    String gender,
    int ageYears,
    String mobile,
    String allergies,
    /** NOT_APPLICABLE, DUE or PAID (K04 §3). */
    String registrationFeeStatus) {}
