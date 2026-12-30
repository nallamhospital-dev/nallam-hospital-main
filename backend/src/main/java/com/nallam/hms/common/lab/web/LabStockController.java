package com.nallam.hms.common.lab.web;

import com.nallam.hms.common.lab.application.LabStock;
import com.nallam.hms.common.lab.application.LabStock.UseKind;
import com.nallam.hms.platform.api.idempotency.Idempotent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lab Stock (docs/modules/07-lab-part2.md §9, slice L3a); Admin sees it, the lab works it. */
@RestController
@RequestMapping("/api/v1/lab/stock")
class LabStockController {

  private static final String SEE = "hasAuthority('lab.kits')";
  private static final String WORK = "hasAuthority('lab.kits') and hasAuthority('lab.work')";
  private static final String OWNER = "hasAuthority('management.view')";

  record UseForm(
      long itemId, @NotNull BigDecimal qty, @NotNull UseKind kind, @Size(max = 200) String note) {}

  record CountedForm(long itemId, @NotNull BigDecimal qty) {}

  record CountForm(@NotNull @Size(max = 500) List<@Valid CountedForm> lines) {}

  record ReviewForm(@Size(max = 300) String note) {}

  private final LabStock stock;

  LabStockController(LabStock stock) {
    this.stock = stock;
  }

  @GetMapping
  @PreAuthorize(SEE)
  List<LabStock.Shelf> shelf() {
    return stock.shelf();
  }

  @PostMapping("/use")
  @Idempotent
  @PreAuthorize(WORK)
  List<LabStock.Shelf> use(@Valid @RequestBody UseForm f) {
    return stock.use(f.itemId(), f.qty(), f.kind(), f.note());
  }

  @PostMapping("/items/{id}/open")
  @Idempotent
  @PreAuthorize(WORK)
  List<LabStock.Shelf> open(@PathVariable long id) {
    return stock.open(id);
  }

  @PostMapping("/items/{id}/lots/{batchId}/discard")
  @PreAuthorize(WORK)
  List<LabStock.Shelf> discard(@PathVariable long id, @PathVariable long batchId) {
    return stock.discardExpired(id, batchId);
  }

  @GetMapping("/uses")
  @PreAuthorize(SEE)
  List<LabStock.UseLine> uses(@RequestParam LocalDate from, @RequestParam LocalDate to) {
    return stock.uses(from, to);
  }

  @GetMapping("/counts")
  @PreAuthorize(SEE)
  List<LabStock.CountView> counts() {
    return stock.counts();
  }

  @PostMapping("/counts")
  @Idempotent
  @PreAuthorize(WORK)
  List<LabStock.CountView> count(@Valid @RequestBody CountForm f) {
    return stock.count(
        f.lines().stream().map(l -> new LabStock.Counted(l.itemId(), l.qty())).toList());
  }

  @PostMapping("/counts/{id}/review")
  @PreAuthorize(OWNER)
  List<LabStock.CountView> review(@PathVariable long id, @Valid @RequestBody ReviewForm f) {
    return stock.review(id, f.note());
  }

  @GetMapping("/used-vs-billed")
  @PreAuthorize(OWNER)
  List<LabStock.Used> usedVsBilled(@RequestParam LocalDate from, @RequestParam LocalDate to) {
    return stock.usedVsBilled(from, to);
  }
}
