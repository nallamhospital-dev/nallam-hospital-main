package com.nallam.hms.common.lab.web;

import com.nallam.hms.common.lab.api.LabVisits;
import com.nallam.hms.common.lab.application.LabVisitDesk;
import com.nallam.hms.platform.api.files.FileResponses;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The counter's side of a lab visit (docs/modules/07-lab.md §8). */
@RestController
@RequestMapping("/api/v1/lab")
class LabVisitController {

  record ConsentForm(@Size(max = 100) String counsellor, boolean preTestDone, boolean signed) {}

  private final LabVisitDesk desk;

  LabVisitController(LabVisitDesk desk) {
    this.desk = desk;
  }

  @PostMapping("/prescriptions")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyAuthority('hbill.create', 'billing.walkin')")
  LabVisitDesk.Prescription addPrescription(
      @RequestParam long patientId, @RequestParam("file") MultipartFile file) throws IOException {
    return desk.addPrescription(patientId, file.getOriginalFilename(), file.getBytes());
  }

  @GetMapping("/visits/{id}/prescription")
  @PreAuthorize("hasAnyAuthority('lab.view', 'hbill.create', 'billing.walkin')")
  ResponseEntity<Resource> prescription(@PathVariable long id) {
    return FileResponses.sendPrivate(desk.prescription(id));
  }

  @PostMapping("/visits/{id}/consent")
  @PreAuthorize("hasAnyAuthority('hbill.create', 'billing.walkin')")
  LabVisits.Visit consent(@PathVariable long id, @Valid @RequestBody ConsentForm body) {
    return desk.giveConsent(
        id, new LabVisits.Consent(body.counsellor(), body.preTestDone(), body.signed()));
  }
}
