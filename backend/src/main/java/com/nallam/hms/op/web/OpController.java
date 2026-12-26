package com.nallam.hms.op.web;

import com.nallam.hms.common.payments.api.PaymentService.Part;
import com.nallam.hms.op.application.CaseSheets;
import com.nallam.hms.op.application.OpViews;
import com.nallam.hms.op.application.OpVisits;
import com.nallam.hms.op.infrastructure.VisitStore;
import com.nallam.hms.platform.api.idempotency.Idempotent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Outpatient (K05). The services recheck each rule; these only check who may ask. */
@RestController
@RequestMapping("/api/v1/op")
class OpController {

  record VisitForm(
      long patientId, long doctorId, boolean emergency, @Size(max = 4) List<Part> payment) {}

  record ReasonForm(@Size(max = 200) String reason) {}

  record SheetForm(
      @Size(max = 2000) String complaints,
      @Size(max = 2000) String history,
      @Size(max = 2000) String examination,
      @Size(max = 1000) String diagnosis,
      @Size(max = 2000) String advice,
      LocalDate followUpDate,
      @Size(max = 40) List<CaseSheets.@Valid @NotNull RxInput> prescription,
      @Size(max = 40) List<@NotNull Long> tests,
      @Size(max = 200) String admitReason) {

    CaseSheets.SheetInput input() {
      return new CaseSheets.SheetInput(
          complaints, history, examination, diagnosis, advice, followUpDate, prescription, tests);
    }
  }

  private final OpVisits visits;
  private final CaseSheets sheets;

  OpController(OpVisits visits, CaseSheets sheets) {
    this.visits = visits;
    this.sheets = sheets;
  }

  @GetMapping("/doctors-today")
  @PreAuthorize("hasAnyAuthority('op.register', 'op.view')")
  List<OpViews.DoctorOption> doctorsToday() {
    return visits.doctorsToday();
  }

  @GetMapping("/fee-preview")
  @PreAuthorize("hasAuthority('op.register')")
  OpViews.FeePreview preview(
      @RequestParam long patientId,
      @RequestParam long doctorId,
      @RequestParam(defaultValue = "false") boolean emergency) {
    return visits.preview(patientId, doctorId, emergency);
  }

  @PostMapping("/visits")
  @Idempotent
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('op.register')")
  OpViews.Visit create(@Valid @RequestBody VisitForm form) {
    return visits.create(form.patientId(), form.doctorId(), form.emergency(), form.payment());
  }

  @GetMapping("/desk")
  @PreAuthorize("hasAuthority('op.view')")
  OpViews.Desk desk(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date) {
    return visits.desk(date);
  }

  @GetMapping("/visits")
  @PreAuthorize("hasAuthority('op.view')")
  OpViews.Page register(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) Long doctorId,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String visitType,
      @RequestParam(required = false) @Size(max = 60) String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    String text = q == null || q.isBlank() ? null : q.strip();
    return visits.register(
        new VisitStore.Filter(
            from,
            to,
            doctorId,
            status == null || status.isBlank() ? null : status,
            visitType == null || visitType.isBlank() ? null : visitType,
            text),
        Math.max(0, Math.min(page, 100_000)),
        Math.max(1, Math.min(size, 100)));
  }

  @GetMapping("/patients/{patientId}/visits")
  @PreAuthorize("hasAuthority('op.view')")
  List<OpViews.Visit> ofPatient(@PathVariable long patientId) {
    return visits.ofPatient(patientId);
  }

  @GetMapping("/visited-this-month")
  @PreAuthorize("hasAuthority('op.view')")
  OpViews.Visited visitedThisMonth() {
    return visits.visitedThisMonth();
  }

  @GetMapping("/visits/{id}")
  @PreAuthorize("hasAnyAuthority('op.view', 'op.consult')")
  OpViews.Detail visit(@PathVariable long id) {
    return sheets.detail(id);
  }

  @PostMapping("/visits/{id}/cancel")
  @PreAuthorize("hasAuthority('op.cancel')")
  OpViews.Visit cancel(@PathVariable long id, @Valid @RequestBody ReasonForm form) {
    return visits.cancel(id, form.reason());
  }

  @PostMapping("/visits/{id}/printed")
  @PreAuthorize("hasAnyAuthority('op.view', 'op.register', 'op.consult')")
  Map<String, Integer> printed(@PathVariable long id) {
    return Map.of("copy", visits.printed(id));
  }

  @GetMapping("/vitals-queue")
  @PreAuthorize("hasAuthority('op.vitals')")
  List<OpViews.Visit> vitalsQueue() {
    return visits.vitalsQueue();
  }

  @PutMapping("/visits/{id}/vitals")
  @PreAuthorize("hasAuthority('op.vitals')")
  OpViews.Visit vitals(
      @PathVariable long id, @RequestBody @Size(max = 12) Map<String, String> form) {
    return visits.saveVitals(id, form);
  }

  @GetMapping("/queue")
  @PreAuthorize("hasAuthority('op.consult')")
  List<OpViews.Visit> queue(@RequestParam(required = false) Long doctorId) {
    return visits.queue(visits.queueDoctor(doctorId));
  }

  @PostMapping("/queue/next")
  @PreAuthorize("hasAuthority('op.consult')")
  OpViews.Visit next(@RequestParam(required = false) Long doctorId) {
    return visits.callNext(visits.queueDoctor(doctorId));
  }

  @PostMapping("/visits/{id}/call")
  @PreAuthorize("hasAuthority('op.consult')")
  OpViews.Visit call(@PathVariable long id, @RequestParam(required = false) Long doctorId) {
    return visits.call(id, visits.queueDoctor(doctorId));
  }

  @PostMapping("/visits/{id}/skip")
  @PreAuthorize("hasAuthority('op.consult')")
  OpViews.Visit skip(@PathVariable long id, @RequestParam(required = false) Long doctorId) {
    return visits.skip(id, visits.queueDoctor(doctorId));
  }

  @PostMapping("/visits/{id}/restore")
  @PreAuthorize("hasAuthority('op.consult')")
  OpViews.Visit restore(@PathVariable long id, @RequestParam(required = false) Long doctorId) {
    return visits.restore(id, visits.queueDoctor(doctorId));
  }

  @PutMapping("/visits/{id}/case-sheet")
  @PreAuthorize("hasAuthority('op.consult')")
  OpViews.Detail save(
      @PathVariable long id,
      @RequestParam(required = false) Long doctorId,
      @Valid @RequestBody SheetForm form) {
    return sheets.save(id, visits.queueDoctor(doctorId), form.input());
  }

  @PostMapping("/visits/{id}/complete")
  @PreAuthorize("hasAuthority('op.consult')")
  OpViews.Detail complete(
      @PathVariable long id,
      @RequestParam(required = false) Long doctorId,
      @Valid @RequestBody SheetForm form) {
    return sheets.complete(id, visits.queueDoctor(doctorId), form.input());
  }

  @PostMapping("/visits/{id}/advise-admission")
  @PreAuthorize("hasAuthority('op.consult')")
  OpViews.Detail admit(
      @PathVariable long id,
      @RequestParam(required = false) Long doctorId,
      @Valid @RequestBody SheetForm form) {
    return sheets.adviseAdmission(
        id, visits.queueDoctor(doctorId), form.input(), form.admitReason());
  }

  @GetMapping("/display")
  @PreAuthorize("hasAuthority('op.view')")
  List<OpViews.DisplayDoctor> display() {
    return visits.display();
  }

  @GetMapping("/medicines")
  @PreAuthorize("hasAuthority('op.consult')")
  List<OpViews.Option> medicines(@RequestParam @Size(min = 2, max = 60) String q) {
    return sheets.searchMedicines(q);
  }

  @GetMapping("/tests")
  @PreAuthorize("hasAuthority('op.consult')")
  List<OpViews.Option> tests(@RequestParam @Size(min = 2, max = 60) String q) {
    return sheets.searchTests(q);
  }
}
