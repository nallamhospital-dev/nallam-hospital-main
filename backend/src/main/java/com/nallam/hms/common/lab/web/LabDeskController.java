package com.nallam.hms.common.lab.web;

import com.nallam.hms.common.lab.application.LabDesk;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The Lab Worklist's collection step (docs/modules/07-lab-part2.md §9, slice L2a). */
@RestController
@RequestMapping("/api/v1/lab")
class LabDeskController {

  record CallForm(@PositiveOrZero int version) {}

  record ScanForm(@NotBlank @Size(max = 24) String code) {}

  private final LabDesk desk;

  LabDeskController(LabDesk desk) {
    this.desk = desk;
  }

  @GetMapping("/worklist")
  @PreAuthorize("hasAuthority('lab.view')")
  LabDesk.Worklist worklist() {
    return desk.worklist();
  }

  @GetMapping("/desk/visits/{id}")
  @PreAuthorize("hasAuthority('lab.view')")
  LabDesk.Visit visit(@PathVariable long id) {
    return desk.visit(id);
  }

  @PostMapping("/desk/visits/{id}/call")
  @PreAuthorize("hasAuthority('lab.work')")
  LabDesk.Visit call(@PathVariable long id, @Valid @RequestBody CallForm body) {
    return desk.call(id, body.version());
  }

  @PostMapping("/desk/visits/{id}/collect")
  @PreAuthorize("hasAuthority('lab.work')")
  LabDesk.Visit collect(@PathVariable long id, @Valid @RequestBody ScanForm body) {
    return desk.collect(id, body.code());
  }

  @GetMapping("/display")
  @PreAuthorize("hasAuthority('lab.view')")
  LabDesk.Display display() {
    return desk.display();
  }
}
