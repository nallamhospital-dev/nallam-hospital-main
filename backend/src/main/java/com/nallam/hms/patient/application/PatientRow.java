package com.nallam.hms.patient.application;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** One line of the patient list or a duplicate match. */
public record PatientRow(
    long id,
    String uhid,
    String fullName,
    String gender,
    int ageYears,
    String ageText,
    String mobile,
    String address,
    String city,
    String allergies,
    LocalDate dob,
    LocalDateTime registeredAt) {}
