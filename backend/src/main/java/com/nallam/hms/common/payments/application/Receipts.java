package com.nallam.hms.common.payments.application;

import com.nallam.hms.common.payments.api.PaymentService;
import com.nallam.hms.common.payments.api.PaymentService.Receipt;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.security.UserNames;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The printable receipt (demo: registration receipt page). */
@Service
public class Receipts {

  public record PatientLine(long id, String uhid, String fullName) {}

  public record View(Receipt receipt, String collectedBy, PatientLine patient, String purpose) {}

  private final PaymentService payments;
  private final PatientDirectory patients;
  private final UserNames userNames;

  Receipts(PaymentService payments, PatientDirectory patients, UserNames userNames) {
    this.payments = payments;
    this.patients = patients;
    this.userNames = userNames;
  }

  @Transactional(readOnly = true)
  public View get(String receiptNo) {
    Receipt r = payments.receipt(receiptNo).orElseThrow(NotFoundException::new);
    PatientLine patient =
        r.patientId() == null
            ? null
            : patients
                .byId(r.patientId())
                .map((PatientRef p) -> new PatientLine(p.id(), p.uhid(), p.fullName()))
                .orElse(null);
    String by = userNames.of(List.of(r.userId())).getOrDefault(r.userId(), "");
    return new View(r, by, patient, purpose(r));
  }

  private static String purpose(Receipt r) {
    String what =
        switch (r.source()) {
          case REG -> "Registration fee (first registration)";
          case OP -> "OP consultation";
          case IP -> "Inpatient";
          case HB -> "Hospital bill";
          case PHARMACY -> "Pharmacy";
        };
    return r.kind().isOut() ? what + " — refund" : what;
  }
}
