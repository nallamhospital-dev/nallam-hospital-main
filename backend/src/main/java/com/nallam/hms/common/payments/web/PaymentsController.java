package com.nallam.hms.common.payments.web;

import com.nallam.hms.common.payments.api.PaymentMode;
import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.common.payments.application.Receipts;
import com.nallam.hms.common.payments.application.RegistrationFees;
import com.nallam.hms.patient.api.PatientForm;
import com.nallam.hms.platform.api.idempotency.Idempotent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The registration fee and receipts (K04 §3, K07 §8). */
@RestController
class PaymentsController {

  /** One mode of a payment, as the demo's pay panel sends it. */
  record PartForm(
      @NotNull PaymentMode mode,
      @NotNull BigDecimal amount,
      BigDecimal tendered,
      @Size(max = 40) String reference) {

    Part part() {
      return new Part(mode, amount, tendered, reference);
    }
  }

  record RegisterRequest(
      @NotNull @Valid PatientForm patient,
      boolean differentPerson,
      @Size(min = 1, max = 4) List<@Valid @NotNull PartForm> payment) {}

  record CollectRequest(@NotNull @Size(min = 1, max = 4) List<@Valid @NotNull PartForm> payment) {}

  private final RegistrationFees fees;
  private final Receipts receipts;

  PaymentsController(RegistrationFees fees, Receipts receipts) {
    this.fees = fees;
    this.receipts = receipts;
  }

  @GetMapping("/api/v1/registration-fee")
  @PreAuthorize("hasAnyAuthority('patient.register', 'patient.view')")
  RegistrationFees.FeeInfo fee() {
    return fees.info();
  }

  /**
   * Register Patient with the fee taken in the same transaction; the service checks cash rights.
   */
  @PostMapping("/api/v1/registrations")
  @Idempotent
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('patient.register')")
  RegistrationFees.Registered register(@Valid @RequestBody RegisterRequest body) {
    return fees.register(
        body.patient().input(),
        body.differentPerson(),
        body.payment() == null ? null : body.payment().stream().map(PartForm::part).toList());
  }

  @PostMapping("/api/v1/patients/{id}/registration-fee")
  @Idempotent
  @PreAuthorize("hasAnyAuthority('op.bill', 'ip.deposit', 'hospital.closing')")
  RegistrationFees.Registered collect(
      @PathVariable long id, @Valid @RequestBody CollectRequest body) {
    return fees.collect(id, body.payment().stream().map(PartForm::part).toList());
  }

  @GetMapping("/api/v1/receipts/{receiptNo}")
  @PreAuthorize("hasAnyAuthority('patient.view', 'shift.report')")
  Receipts.View receipt(@PathVariable @Pattern(regexp = "RCT-\\d{4}-\\d{6}") String receiptNo) {
    return receipts.get(receiptNo);
  }
}
