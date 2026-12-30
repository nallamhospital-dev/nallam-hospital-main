package com.nallam.hms.store.web;

import com.nallam.hms.common.stock.api.MovementType;
import com.nallam.hms.platform.api.idempotency.Idempotent;
import com.nallam.hms.store.application.Corrections;
import com.nallam.hms.store.application.Receiving;
import com.nallam.hms.store.application.StockInsights;
import com.nallam.hms.store.application.StoreQueries;
import com.nallam.hms.store.application.StoreViews;
import com.nallam.hms.store.application.Transfers;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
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

/** Central Store (K09). The services recheck each rule; these only check who may ask. */
@RestController
@RequestMapping("/api/v1/store")
class StoreController {

  record GrnLineForm(
      long itemId,
      @Size(max = 40) String batchNo,
      LocalDate mfgDate,
      LocalDate expiryDate,
      @NotNull BigDecimal invoiceQty,
      @NotNull BigDecimal receivedQty,
      @NotNull BigDecimal rate,
      BigDecimal mrp) {}

  record GrnForm(
      long supplierId,
      @Size(max = 40) String invoiceNo,
      LocalDate invoiceDate,
      @Size(max = 200) String docsNote,
      @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal billTotal,
      @NotNull @Size(min = 1, max = 200) List<@Valid @NotNull GrnLineForm> lines) {}

  record TransferLineForm(long batchId, @NotNull BigDecimal qty) {}

  record TransferForm(
      @NotNull @Size(min = 1, max = 200) List<@Valid @NotNull TransferLineForm> lines,
      @Size(max = 200) String note) {}

  record CorrectionForm(
      @NotNull @Size(max = 20) String place,
      long batchId,
      @NotNull BigDecimal physicalQty,
      @Size(max = 30) String reason,
      @Size(max = 300) String description) {}

  private final Receiving receiving;
  private final Transfers transfers;
  private final Corrections corrections;
  private final StoreQueries queries;

  private final StockInsights stockInsights;

  StoreController(
      Receiving receiving,
      Transfers transfers,
      Corrections corrections,
      StoreQueries queries,
      StockInsights stockInsights) {
    this.stockInsights = stockInsights;
    this.receiving = receiving;
    this.transfers = transfers;
    this.corrections = corrections;
    this.queries = queries;
  }

  @GetMapping("/items")
  @PreAuthorize("hasAnyAuthority('grn.create', 'inventory.view')")
  List<StoreViews.Option> items(
      @RequestParam(defaultValue = "") @Size(max = 60) String q,
      @RequestParam(defaultValue = "false") boolean receiving) {
    return queries.items(q, receiving);
  }

  @GetMapping("/items/prices")
  @PreAuthorize("hasAuthority('grn.create')")
  List<StoreViews.Price> prices(@RequestParam @Size(min = 1, max = 200) Set<Long> ids) {
    return receiving.prices(ids);
  }

  @GetMapping("/suppliers")
  @PreAuthorize("hasAuthority('grn.create')")
  List<StoreViews.Option> suppliers() {
    return queries.suppliers();
  }

  @PostMapping("/grns")
  @Idempotent
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('grn.create') and hasAuthority('grn.post')")
  StoreViews.Grn receive(@Valid @RequestBody GrnForm f) {
    return receiving.receive(
        new Receiving.NewGrn(
            f.supplierId(),
            f.invoiceNo(),
            f.invoiceDate(),
            f.docsNote(),
            f.billTotal(),
            f.lines().stream()
                .map(
                    l ->
                        new Receiving.NewLine(
                            l.itemId(),
                            l.batchNo(),
                            l.mfgDate(),
                            l.expiryDate(),
                            l.invoiceQty(),
                            l.receivedQty(),
                            l.rate(),
                            l.mrp()))
                .toList()));
  }

  @GetMapping("/grns")
  @PreAuthorize("hasAuthority('grn.view')")
  List<StoreViews.GrnRow> grns(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) @Size(max = 20) String status) {
    return receiving.list(from, to, status);
  }

  @GetMapping("/grns/invoice-check")
  @PreAuthorize("hasAuthority('grn.create')")
  StoreViews.InvoiceCheck invoiceCheck(
      @RequestParam long supplierId, @RequestParam @Size(min = 1, max = 40) String invoiceNo) {
    return receiving.checkInvoice(supplierId, invoiceNo);
  }

  @GetMapping("/grns/{id}")
  @PreAuthorize("hasAuthority('grn.view')")
  StoreViews.Grn grn(@PathVariable long id) {
    return receiving.view(id);
  }

  @GetMapping("/shelf/{place}")
  @PreAuthorize("hasAuthority('inventory.view')")
  StoreViews.Shelf shelf(@PathVariable @Size(max = 20) String place) {
    return queries.shelf(place);
  }

  @GetMapping("/transfers/suggestions")
  @PreAuthorize("hasAuthority('store.transfer')")
  List<StoreViews.RefillSuggestion> suggestions() {
    return transfers.refillSuggestions();
  }

  @PostMapping("/transfers")
  @Idempotent
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('store.transfer')")
  StoreViews.TransferRow transfer(@Valid @RequestBody TransferForm f) {
    return transfers.toPharmacy(
        f.lines().stream().map(l -> new Transfers.NewLine(l.batchId(), l.qty())).toList(),
        f.note());
  }

  @GetMapping("/transfers")
  @PreAuthorize("hasAnyAuthority('store.transfer', 'inventory.view')")
  List<StoreViews.TransferRow> transfers(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return transfers.history(from, to);
  }

  @PostMapping("/corrections")
  @Idempotent
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('adjustment.request')")
  StoreViews.AdjustmentRow correct(@Valid @RequestBody CorrectionForm f) {
    return corrections.raise(f.place(), f.batchId(), f.physicalQty(), f.reason(), f.description());
  }

  @GetMapping("/corrections")
  @PreAuthorize("hasAuthority('adjustment.view')")
  List<StoreViews.AdjustmentRow> corrections(
      @RequestParam(required = false) @Size(max = 10) String status) {
    return corrections.list(status);
  }

  @GetMapping("/insights")
  @PreAuthorize("hasAuthority('inventory.view') and hasAuthority('store.transfer')")
  StockInsights.Insights insights() {
    return stockInsights.store();
  }

  @GetMapping("/history")
  @PreAuthorize("hasAuthority('movement.view')")
  StoreViews.HistoryPage history(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) @Size(max = 20) String place,
      @RequestParam(required = false) Long itemId,
      @RequestParam(required = false) MovementType type,
      @RequestParam(defaultValue = "0") int page) {
    return queries.history(from, to, place, itemId, type, page);
  }
}
