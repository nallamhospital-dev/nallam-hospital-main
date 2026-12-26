package com.nallam.hms.store.web;

import com.nallam.hms.platform.api.idempotency.Idempotent;
import com.nallam.hms.store.application.BatchActions;
import com.nallam.hms.store.application.PlaceStock;
import com.nallam.hms.store.application.StockRequests;
import com.nallam.hms.store.application.StoreViews;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Stock requests, My Stock and Expiry & Batches (K09 §4, §5, §7). */
@RestController
@RequestMapping("/api/v1/store")
class StockRequestController {

  record LineForm(long itemId, @NotNull BigDecimal qty) {}

  record AskForm(
      @NotNull @Size(max = 20) String place,
      @NotNull @Size(min = 1, max = 50) List<@Valid @NotNull LineForm> lines,
      @Size(max = 200) String note) {}

  record IssueForm(
      @NotNull @Size(max = 50) List<@Valid @NotNull LineForm> lines,
      @Size(max = 200) String note,
      @Size(max = 100) String receiver) {}

  record GotForm(long batchId, @NotNull BigDecimal qty) {}

  record ReceiveForm(@NotNull @Size(max = 200) List<@Valid @NotNull GotForm> lines) {}

  record NoteForm(@Size(max = 200) String note) {}

  record ResolveForm(boolean found, @Size(max = 200) String note) {}

  record UseForm(
      long batchId,
      @NotNull BigDecimal qty,
      @Size(max = 12) String kind,
      @Size(max = 200) String note) {}

  record BatchForm(@Size(max = 200) String reason, BigDecimal qty) {}

  private final StockRequests requests;
  private final PlaceStock places;
  private final BatchActions batches;

  StockRequestController(StockRequests requests, PlaceStock places, BatchActions batches) {
    this.requests = requests;
    this.places = places;
    this.batches = batches;
  }

  @GetMapping("/my-places")
  @PreAuthorize("hasAuthority('stock.request')")
  List<StoreViews.Place> myPlaces() {
    return requests.myPlaces().stream()
        .map(p -> new StoreViews.Place(p.id(), p.code(), p.name()))
        .toList();
  }

  @PostMapping("/requests")
  @Idempotent
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('stock.request')")
  StoreViews.RequestView ask(@Valid @RequestBody AskForm f) {
    return requests.ask(
        f.place(),
        f.lines().stream().map(l -> new StockRequests.NewLine(l.itemId(), l.qty())).toList(),
        f.note());
  }

  /** The person's own places' requests. */
  @GetMapping("/requests")
  @PreAuthorize("hasAuthority('stock.request')")
  List<StoreViews.RequestView> mine() {
    return requests.list(false);
  }

  @GetMapping("/requests/inbox")
  @PreAuthorize("hasAuthority('stock.issue')")
  List<StoreViews.RequestView> inbox() {
    return requests.list(true);
  }

  @PostMapping("/requests/{id}/cancel")
  @PreAuthorize("hasAuthority('stock.request')")
  StoreViews.RequestView cancel(@PathVariable long id) {
    return requests.cancel(id);
  }

  @PostMapping("/requests/{id}/issue")
  @Idempotent
  @PreAuthorize("hasAuthority('stock.issue')")
  StoreViews.RequestView issue(@PathVariable long id, @Valid @RequestBody IssueForm f) {
    return requests.issue(
        id,
        f.lines().stream().map(l -> new StockRequests.Give(l.itemId(), l.qty())).toList(),
        f.note(),
        f.receiver());
  }

  @PostMapping("/requests/{id}/refuse")
  @PreAuthorize("hasAuthority('stock.issue')")
  StoreViews.RequestView refuse(@PathVariable long id, @Valid @RequestBody NoteForm f) {
    return requests.refuse(id, f.note());
  }

  @PostMapping("/requests/{id}/receive")
  @Idempotent
  @PreAuthorize("hasAuthority('stock.request')")
  StoreViews.RequestView receive(@PathVariable long id, @Valid @RequestBody ReceiveForm f) {
    return requests.receive(
        id, f.lines().stream().map(l -> new StockRequests.Got(l.batchId(), l.qty())).toList());
  }

  @PostMapping("/requests/{id}/resolve")
  @PreAuthorize("hasAuthority('stock.issue')")
  StoreViews.RequestView resolve(@PathVariable long id, @Valid @RequestBody ResolveForm f) {
    return requests.resolveShort(id, f.found(), f.note());
  }

  @GetMapping("/places/{place}/shelf")
  @PreAuthorize("hasAuthority('stock.request')")
  StoreViews.Shelf placeShelf(@PathVariable @Size(max = 20) String place) {
    return places.shelf(place);
  }

  @PostMapping("/places/{place}/use")
  @Idempotent
  @PreAuthorize("hasAuthority('stock.request')")
  StoreViews.Shelf use(@PathVariable @Size(max = 20) String place, @Valid @RequestBody UseForm f) {
    return places.use(place, f.batchId(), f.qty(), f.kind(), f.note());
  }

  @PostMapping("/places/{place}/return")
  @Idempotent
  @PreAuthorize("hasAuthority('stock.request')")
  StoreViews.Shelf returnToStore(
      @PathVariable @Size(max = 20) String place, @Valid @RequestBody UseForm f) {
    return places.returnToStore(place, f.batchId(), f.qty(), f.note());
  }

  @PostMapping("/batches/{id}/quarantine")
  @PreAuthorize("hasAuthority('batch.manage')")
  StoreViews.Shelf quarantine(@PathVariable long id, @Valid @RequestBody BatchForm f) {
    return batches.quarantine(id, true, f.reason());
  }

  @PostMapping("/batches/{id}/release")
  @PreAuthorize("hasAuthority('batch.manage')")
  StoreViews.Shelf release(@PathVariable long id, @Valid @RequestBody BatchForm f) {
    return batches.quarantine(id, false, f.reason());
  }

  @PostMapping("/batches/{id}/write-off")
  @PreAuthorize("hasAuthority('batch.manage')")
  StoreViews.Shelf writeOff(@PathVariable long id) {
    return batches.writeOffExpired(id);
  }

  @PostMapping("/batches/{id}/supplier-return")
  @Idempotent
  @PreAuthorize("hasAuthority('batch.manage')")
  StoreViews.Shelf supplierReturn(@PathVariable long id, @Valid @RequestBody BatchForm f) {
    return batches.returnToSupplier(id, f.qty(), f.reason());
  }
}
