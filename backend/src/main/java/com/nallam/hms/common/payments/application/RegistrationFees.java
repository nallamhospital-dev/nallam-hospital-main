package com.nallam.hms.common.payments.application;

import com.nallam.hms.common.payments.api.PaymentKind;
import com.nallam.hms.common.payments.api.PaymentService;
import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.common.payments.api.PaymentService.Receipt;
import com.nallam.hms.common.payments.api.PaymentSource;
import com.nallam.hms.common.payments.domain.PaymentError;
import com.nallam.hms.common.payments.domain.PaymentRules;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientInput;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.patient.api.PatientRegistration;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.Permissions;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one-time registration fee (K04 §3): its own REG receipt, never charged twice, never charged
 * to a patient registered while no fee was set. The patient, the receipt and both audit lines are
 * written in one transaction.
 */
@Service
public class RegistrationFees {

  /** Same key the patient module reads when it decides DUE or NOT_APPLICABLE. */
  static final String FEE = "op.registrationFee";

  /** The demo's cash roles (clinical.js canCollectCash). */
  static final List<String> CASH_PERMISSIONS =
      List.of(Permissions.OP_BILL, Permissions.IP_DEPOSIT, Permissions.HOSPITAL_CLOSING);

  public record FeeInfo(BigDecimal amount, boolean canCollect) {}

  public record Registered(long patientId, String uhid, String feeStatus, String receiptNo) {}

  private static final Logger log = LoggerFactory.getLogger(RegistrationFees.class);

  private final PatientRegistration registration;
  private final PatientDirectory patients;
  private final PaymentService payments;
  private final SettingsReader settings;
  private final AuditTrail audit;
  private final CurrentUser currentUser;

  RegistrationFees(
      PatientRegistration registration,
      PatientDirectory patients,
      PaymentService payments,
      SettingsReader settings,
      AuditTrail audit,
      CurrentUser currentUser) {
    this.registration = registration;
    this.patients = patients;
    this.payments = payments;
    this.settings = settings;
    this.audit = audit;
    this.currentUser = currentUser;
  }

  @Transactional(readOnly = true)
  public FeeInfo info() {
    return new FeeInfo(fee().orElse(null), canCollect());
  }

  /** Register Patient with the fee paid in the same step (K04 §3 "cash role on the page"). */
  @Transactional
  public Registered register(PatientInput input, boolean differentPerson, List<Part> payment) {
    if (payment != null && !canCollect()) {
      throw new PermissionDeniedException(PaymentError.NOT_A_CASH_USER);
    }
    PatientRef patient = registration.registerPatient(input, differentPerson);
    String receiptNo = null;
    String status = patient.registrationFeeStatus();
    if (payment != null) {
      receiptNo = collect(patient, payment).receiptNo();
      status = "PAID";
    }
    return new Registered(patient.id(), patient.uhid(), status, receiptNo);
  }

  /** Collect from the profile when the fee is DUE. */
  @Transactional
  public Registered collect(long patientId, List<Part> payment) {
    if (!canCollect()) {
      throw new PermissionDeniedException(PaymentError.NOT_A_CASH_USER);
    }
    PatientRef patient = patients.byId(patientId).orElseThrow(NotFoundException::new);
    Receipt receipt = collect(patient, payment);
    return new Registered(patient.id(), patient.uhid(), "PAID", receipt.receiptNo());
  }

  private Receipt collect(PatientRef patient, List<Part> payment) {
    if (!"DUE".equals(patient.registrationFeeStatus())) {
      throw new ConflictException(PaymentError.NO_FEE_DUE);
    }
    BigDecimal fee = fee().orElseThrow(() -> new BusinessRuleException(PaymentError.FEE_NOT_SET));
    BigDecimal paid = PaymentRules.total(PaymentRules.clean(payment));
    if (paid.compareTo(fee) != 0) {
      throw new BusinessRuleException(PaymentError.FEE_AMOUNT, fee.toPlainString());
    }
    Receipt receipt =
        payments.collect(
            new PaymentService.Purpose(
                PaymentKind.PAYMENT,
                PaymentSource.REG,
                patient.id(),
                null,
                null,
                "PATIENT_REG",
                patient.id()),
            payment);
    // The status check above and this update both read the row; the update only moves DUE → PAID,
    // so two counters collecting at once cannot both succeed.
    if (!registration.markRegistrationFeePaid(patient.id())) {
      throw new ConflictException(PaymentError.NO_FEE_DUE);
    }
    audit.record(
        "REGISTRATION_FEE_PAID",
        "PATIENT",
        Long.toString(patient.id()),
        Map.of(
            "receiptNo",
            receipt.receiptNo(),
            "amount",
            fee.toPlainString(),
            "modes",
            receipt.parts().stream()
                .map(p -> p.mode().name())
                .distinct()
                .collect(Collectors.joining(","))));
    log.info("Registration fee paid patientId={} receiptNo={}", patient.id(), receipt.receiptNo());
    return receipt;
  }

  private Optional<BigDecimal> fee() {
    return settings
        .amount(FEE)
        .filter(v -> v.signum() > 0)
        .map(v -> v.setScale(2, RoundingMode.HALF_UP));
  }

  private boolean canCollect() {
    return CASH_PERMISSIONS.stream().anyMatch(currentUser::has);
  }
}
