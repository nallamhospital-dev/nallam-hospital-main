package com.nallam.hms.common.shifts.web;

import com.nallam.hms.common.shifts.application.ShiftViews;
import com.nallam.hms.common.shifts.application.ShiftWorkflow;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** My Shift, Shift Report and Shift Register (K13 §6). */
@RestController
@RequestMapping("/api/v1/shifts")
class ShiftController {

  record StartRequest(
      @NotNull @Size(max = 30) String slotName, @NotNull Map<Integer, Integer> count) {}

  record CloseRequest(
      int version,
      @NotNull Map<Integer, Integer> count,
      Long handoverTo,
      @Size(max = 200) String note) {}

  record NoteRequest(@Size(max = 200) String note) {}

  private final ShiftWorkflow shifts;

  ShiftController(ShiftWorkflow shifts) {
    this.shifts = shifts;
  }

  @GetMapping("/current")
  @PreAuthorize("hasAuthority('shift.own')")
  ShiftViews.Current current() {
    return shifts.current();
  }

  @GetMapping("/mine")
  @PreAuthorize("hasAuthority('shift.own')")
  List<ShiftViews.Row> mine() {
    return shifts.mine();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('shift.own')")
  ShiftViews.Report start(@Valid @RequestBody StartRequest body) {
    return shifts.start(new ShiftWorkflow.StartCommand(body.slotName(), body.count()));
  }

  @PostMapping("/{id}/close")
  @PreAuthorize("hasAuthority('shift.own')")
  ShiftViews.Report close(@PathVariable long id, @Valid @RequestBody CloseRequest body) {
    return shifts.close(
        id,
        new ShiftWorkflow.CloseCommand(
            body.version(), body.count(), body.handoverTo(), body.note()));
  }

  @PostMapping("/{id}/handover/accept")
  @PreAuthorize("hasAuthority('shift.own')")
  ShiftViews.Report accept(@PathVariable long id, @Valid @RequestBody NoteRequest body) {
    return shifts.acceptHandover(id, body.note());
  }

  @PostMapping("/{id}/handover/reject")
  @PreAuthorize("hasAuthority('shift.own')")
  ShiftViews.Report reject(@PathVariable long id, @Valid @RequestBody NoteRequest body) {
    return shifts.rejectHandover(id, body.note());
  }

  /** The service lets the cashier and the receiver open their own report. */
  @GetMapping("/{id}")
  @PreAuthorize("hasAnyAuthority('shift.own', 'shift.report')")
  ShiftViews.Report report(@PathVariable long id) {
    return shifts.report(id);
  }

  @PostMapping("/{id}/verify")
  @PreAuthorize("hasAuthority('shift.report')")
  ShiftViews.Report verify(@PathVariable long id) {
    return shifts.verify(id);
  }

  @GetMapping
  @PreAuthorize("hasAuthority('shift.report')")
  ShiftViews.Register register(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return shifts.register(from, to);
  }

  @GetMapping("/outside")
  @PreAuthorize("hasAuthority('shift.report')")
  List<ShiftViews.Transaction> outside(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return shifts.outside(from, to);
  }
}
