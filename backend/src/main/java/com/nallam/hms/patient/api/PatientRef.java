package com.nallam.hms.patient.api;

/** The few facts a bill, visit or test needs about its patient; allergies are a safety alert. */
public record PatientRef(
    long id,
    String uhid,
    String fullName,
    String gender,
    int ageYears,
    /** As people say it: "34y", "8 months", "12 days". */
    String ageText,
    String mobile,
    String allergies,
    /** NOT_APPLICABLE, DUE or PAID (K04 §3). */
    String registrationFeeStatus,
    /** For age on a given day, e.g. the lab's reference range on the collection date (LR-29). */
    java.time.LocalDate dob,
    /** Agreed at registration to get messages on WhatsApp. */
    boolean whatsappConsent) {}
