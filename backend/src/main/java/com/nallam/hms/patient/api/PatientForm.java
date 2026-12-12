package com.nallam.hms.patient.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * The registration / edit form as it arrives from the screen. Shapes are checked here (also for the
 * register-and-pay request of the common boxes); the age / date of birth rule in the service.
 */
public record PatientForm(
    @NotNull @Size(min = 2, max = 100) @Pattern(regexp = ".*\\S.*\\S.*") String fullName,
    @NotNull Gender gender,
    LocalDate dob,
    @Min(0) @Max(120) Integer age,
    @NotNull
        @Pattern(regexp = "(\\+91)?[6-9]\\d{9}", message = "Enter a valid 10-digit mobile number.")
        String mobile,
    @Pattern(regexp = "(\\d{10})?", message = "Enter a valid 10-digit number.") String altMobile,
    @Email(regexp = "([^\\s@]+@[^\\s@]+\\.[^\\s@]{2,})?") @Size(max = 120) String email,
    @Size(max = 200) String address,
    @Size(max = 60) String city,
    @Pattern(regexp = "(\\d{6})?", message = "Pincode must be 6 digits.") String pincode,
    @Size(max = 100) String guardianName,
    @Pattern(regexp = "(A\\+|A-|B\\+|B-|AB\\+|AB-|O\\+|O-)?") String bloodGroup,
    @Size(max = 200) String allergies,
    Boolean whatsappConsent) {

  public PatientInput input() {
    return new PatientInput(
        fullName,
        gender,
        dob,
        age,
        mobile,
        altMobile,
        email,
        address,
        city,
        pincode,
        guardianName,
        bloodGroup,
        allergies,
        whatsappConsent == null || whatsappConsent);
  }
}
