package com.nallam.hms.patient.application;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record PatientView(
    long id,
    String uhid,
    String fullName,
    String gender,
    LocalDate dob,
    boolean dobEstimated,
    int ageYears,
    String ageText,
    String mobile,
    String altMobile,
    String email,
    String address,
    String city,
    String pincode,
    String guardianName,
    String bloodGroup,
    String allergies,
    boolean whatsappConsent,
    String registrationFeeStatus,
    LocalDateTime registeredAt,
    String registeredBy,
    int version) {}
