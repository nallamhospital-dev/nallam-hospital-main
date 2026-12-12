package com.nallam.hms.patient.application;

import com.nallam.hms.patient.domain.Gender;
import java.time.LocalDate;

/** Registration / edit form, already checked for shape by the web layer. */
public record PatientInput(
    String fullName,
    Gender gender,
    LocalDate dob,
    Integer age,
    String mobile,
    String altMobile,
    String email,
    String address,
    String city,
    String pincode,
    String guardianName,
    String bloodGroup,
    String allergies,
    boolean whatsappConsent) {}
