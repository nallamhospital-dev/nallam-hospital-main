package com.nallam.hms.common.bills.web;

import com.nallam.hms.common.bills.application.BillViews;
import com.nallam.hms.common.bills.application.HospitalBilling;
import com.nallam.hms.common.bills.domain.BillStatus;
import com.nallam.hms.common.lab.api.LabVisits;
import com.nallam.hms.common.orders.api.OrderEnums.Priority;
import com.nallam.hms.common.payments.api.PaymentMode;
import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.platform.api.idempotency.Idempotent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Hospital / walk-in bills (K07 §3, §5, §7). Each money step rechecks its rules in the service. */
@RestController
@RequestMapping("/api/v1/bills")
class BillController {

  record PartForm(
      @NotNull PaymentMode mode,
      @NotNull BigDecimal amount,
      BigDecimal tendered,
      @Size(max = 40) String reference) {

    Part part() {
      return new Part(mode, amount, tendered, reference);
    }
  }

  record LineForm(
      long tariffId, @NotNull BigDecimal qty, @Size(max = 100) List<@NotNull Long> requestItems) {}

  record ConsentForm(@Size(max = 100) String counsellor, boolean preTestDone, boolean signed) {}

  record LabForm(
      Priority priority,
      @Size(max = 300) String clinicalNotes,
      Long prescriptionFileId,
      @Valid ConsentForm consent,
      Boolean pregnant) {

    LabVisits.Request request() {
      return new LabVisits.Request(
          priority,
          clinicalNotes,
          prescriptionFileId,
          consent == null
              ? null
              : new LabVisits.Consent(
                  consent.counsellor(), consent.preTestDone(), consent.signed()),
          pregnant);
    }
  }

  record CreateRequest(
      long patientId,
      @Size(max = 8) String requestedBy,
      Long doctorId,
      @Size(max = 100) String outsideDoctor,
      @NotNull @Size(min = 1, max = 100) List<@Valid @NotNull LineForm> lines,
      BigDecimal discount,
      @Size(max = 200) String discountReason,
      @Size(max = 4) List<@Valid @NotNull PartForm> payment,
      @Valid LabForm lab) {}

  record PayRequest(@NotNull @Size(min = 1, max = 4) List<@Valid @NotNull PartForm> payment) {}

  record CreditRequest(@Size(max = 10) String type, @Size(max = 200) String reason) {}

  record CancelRequest(int version, @Size(max = 200) String reason) {}

  private final HospitalBilling billing;

  BillController(HospitalBilling billing) {
    this.billing = billing;
  }

  @GetMapping("/tariff")
  @PreAuthorize("hasAnyAuthority('hbill.create', 'billing.walkin')")
  List<BillViews.TariffOption> tariff(@RequestParam(defaultValue = "") @Size(max = 60) String q) {
    return billing.searchTariff(q);
  }

  @GetMapping("/lab-tests")
  @PreAuthorize("hasAnyAuthority('hbill.create', 'billing.walkin')")
  List<BillViews.LabTest> labTests(@RequestParam @Size(max = 100) List<Long> tariffIds) {
    return billing.labTests(tariffIds);
  }

  @GetMapping("/doctors")
  @PreAuthorize("hasAnyAuthority('hbill.create', 'billing.walkin')")
  List<BillViews.DoctorOption> doctors() {
    return billing.doctors();
  }

  @PostMapping
  @Idempotent
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyAuthority('hbill.create', 'billing.walkin')")
  BillViews.Bill create(@Valid @RequestBody CreateRequest body) {
    return billing.create(
        new HospitalBilling.NewBill(
            body.patientId(),
            body.requestedBy(),
            body.doctorId(),
            body.outsideDoctor(),
            body.lines().stream()
                .map(l -> new HospitalBilling.NewLine(l.tariffId(), l.qty(), l.requestItems()))
                .toList(),
            body.discount(),
            body.discountReason(),
            body.payment() == null ? null : body.payment().stream().map(PartForm::part).toList(),
            body.lab() == null ? null : body.lab().request()));
  }

  @GetMapping("/desk")
  @PreAuthorize("hasAnyAuthority('hbill.collect', 'op.bill')")
  List<BillViews.Row> desk() {
    return billing.desk();
  }

  @GetMapping("/by-patient/{patientId}")
  @PreAuthorize("hasAnyAuthority('hbill.view', 'billing.view')")
  BillViews.PatientBills ofPatient(@PathVariable long patientId) {
    return billing.ofPatient(patientId);
  }

  @PostMapping("/{id}/credit")
  @PreAuthorize("hasAnyAuthority('hbill.create', 'billing.walkin')")
  BillViews.Bill credit(@PathVariable long id, @Valid @RequestBody CreditRequest body) {
    return billing.markCredit(id, body.type(), body.reason());
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyAuthority('hbill.view', 'billing.view')")
  BillViews.Bill get(@PathVariable long id) {
    return billing.view(id);
  }

  @GetMapping
  @PreAuthorize("hasAnyAuthority('hbill.view', 'billing.view')")
  BillViews.Page register(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) @Size(max = 60) String q,
      @RequestParam(required = false) BillStatus status,
      @RequestParam(defaultValue = "0") int page) {
    return billing.register(from, to, q, status, page);
  }

  @PostMapping("/{id}/payments")
  @Idempotent
  @PreAuthorize("hasAnyAuthority('hbill.collect', 'op.bill')")
  BillViews.Bill pay(@PathVariable long id, @Valid @RequestBody PayRequest body) {
    return billing.collect(id, body.payment().stream().map(PartForm::part).toList());
  }

  @PostMapping("/{id}/cancel")
  @PreAuthorize("hasAnyAuthority('hbill.cancel.request', 'billing.walkin')")
  BillViews.Bill cancel(@PathVariable long id, @Valid @RequestBody CancelRequest body) {
    return billing.requestCancel(id, body.version(), body.reason());
  }

  @PostMapping("/{id}/refund")
  @Idempotent
  @PreAuthorize("hasAnyAuthority('hbill.collect', 'op.bill')")
  BillViews.Bill refund(@PathVariable long id, @Valid @RequestBody PayRequest body) {
    return billing.payRefund(id, body.payment().stream().map(PartForm::part).toList());
  }
}
