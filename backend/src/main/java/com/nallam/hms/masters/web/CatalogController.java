package com.nallam.hms.masters.web;

import com.nallam.hms.masters.application.BillNames;
import com.nallam.hms.masters.application.CatalogService;
import com.nallam.hms.masters.application.CatalogService.ItemInput;
import com.nallam.hms.masters.application.CatalogService.SupplierInput;
import com.nallam.hms.masters.infrastructure.CatalogStore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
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

/** Item List, Suppliers and stock places (docs/modules/03-masters.md §6). */
@RestController
@RequestMapping("/api/v1/masters")
class CatalogController {

  record ItemForm(
      @NotNull @Pattern(regexp = "MEDICINE|CONSUMABLE|GENERAL") String itemType,
      @NotBlank @Size(max = 120) String brandName,
      @Size(max = 160) String genericName,
      @Size(max = 200) String composition,
      @Size(max = 40) String strength,
      @Size(max = 30) String form,
      @Size(max = 100) String manufacturer,
      @Size(max = 60) String category,
      @NotBlank @Size(max = 20) String unit,
      @Size(max = 40) String packSize,
      @Size(max = 40) String purchaseUnit,
      @Min(1) @Max(100000) int conversion,
      @Pattern(regexp = "(\\d{4,8})?", message = "HSN is 4 to 8 digits.") String hsnCode,
      @NotNull BigDecimal gstPct,
      @NotNull @DecimalMin("0") @DecimalMax("9999999") BigDecimal reorderLevel,
      @DecimalMin("0") @DecimalMax("9999999") BigDecimal minStockLevel,
      @Size(max = 80) String storage,
      @Size(max = 40) String barcode,
      int version) {

    ItemInput input() {
      return new ItemInput(
          itemType,
          brandName,
          genericName,
          composition,
          strength,
          form,
          manufacturer,
          category,
          unit,
          packSize,
          purchaseUnit,
          conversion,
          hsnCode,
          gstPct,
          reorderLevel,
          minStockLevel,
          storage,
          barcode);
    }
  }

  record Activation(boolean active, int version) {}

  record SupplierForm(
      @NotBlank @Size(max = 120) String name,
      @NotBlank @Size(max = 100) String contactPerson,
      @NotBlank
          @Pattern(
              regexp = "\\+?[0-9][0-9 -]{7,18}",
              message = "Enter a phone number, e.g. +91 94430 00000.")
          String phone,
      @Email @Size(max = 120) String email,
      @NotBlank @Size(max = 300) String address,
      @NotBlank String gstNumber,
      @Size(max = 60) String drugLicenceNo,
      @NotNull @Pattern(regexp = "ACTIVE|INACTIVE") String status,
      @Size(max = 200) String remarks,
      int version) {

    SupplierInput input() {
      return new SupplierInput(
          name, contactPerson, phone, email, address, gstNumber, drugLicenceNo, status, remarks);
    }
  }

  record ItemsForm(@NotNull @Size(min = 1, max = 200) List<@Valid @NotNull ItemForm> items) {}

  record BillName(@NotBlank @Size(max = 160) String name, @Size(max = 40) String code) {}

  record MatchForm(
      long supplierId, @NotNull @Size(min = 1, max = 200) List<@Valid @NotNull BillName> names) {}

  record ChosenName(@NotBlank @Size(max = 160) String name, long itemId) {}

  record ChosenForm(@NotNull @Size(min = 1, max = 200) List<@Valid @NotNull ChosenName> names) {}

  private final CatalogService catalog;
  private final BillNames billNames;

  CatalogController(CatalogService catalog, BillNames billNames) {
    this.catalog = catalog;
    this.billNames = billNames;
  }

  @GetMapping("/items")
  @PreAuthorize("hasAuthority('medicine.view')")
  CatalogService.ItemPage items(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) @Pattern(regexp = "MEDICINE|CONSUMABLE|GENERAL|") String type,
      @RequestParam(required = false) String category,
      @RequestParam(required = false) String form,
      @RequestParam(required = false) Boolean active,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "item,asc")
          @Pattern(
              regexp =
                  "(code|item|type|generic|strength|category|unit|gst|reorder|status),(asc|desc)")
          String sort) {
    return catalog.items(q, type, category, form, active, page, sort);
  }

  @GetMapping("/items/{id}")
  @PreAuthorize("hasAuthority('medicine.view')")
  CatalogStore.Item item(@PathVariable long id) {
    return catalog.item(id);
  }

  @PostMapping("/items")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('medicine.manage')")
  CatalogStore.Item addItem(@Valid @RequestBody ItemForm body) {
    return catalog.addItem(body.input());
  }

  @PostMapping("/items/bulk")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('medicine.manage')")
  List<CatalogStore.Item> addItems(@Valid @RequestBody ItemsForm body) {
    return catalog.addItems(body.items().stream().map(ItemForm::input).toList());
  }

  /** A read sent as POST because a bill's names do not fit in an address. */
  @PostMapping("/items/match")
  @PreAuthorize("hasAuthority('grn.create')")
  List<BillNames.Answer> match(@Valid @RequestBody MatchForm body) {
    return billNames.match(
        body.supplierId(),
        body.names().stream().map(n -> new BillNames.Wanted(n.name(), n.code())).toList());
  }

  @PutMapping("/suppliers/{id}/item-names")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAuthority('grn.create')")
  void remember(@PathVariable long id, @Valid @RequestBody ChosenForm body) {
    billNames.remember(
        id, body.names().stream().map(n -> new BillNames.Chosen(n.name(), n.itemId())).toList());
  }

  @PutMapping("/items/{id}")
  @PreAuthorize("hasAuthority('medicine.manage')")
  CatalogStore.Item updateItem(@PathVariable long id, @Valid @RequestBody ItemForm body) {
    return catalog.updateItem(id, body.version(), body.input());
  }

  @PutMapping("/items/{id}/active")
  @PreAuthorize("hasAuthority('medicine.manage')")
  CatalogStore.Item setItemActive(@PathVariable long id, @RequestBody Activation body) {
    return catalog.setItemActive(id, body.version(), body.active());
  }

  @GetMapping("/suppliers")
  @PreAuthorize("hasAuthority('supplier.view')")
  List<CatalogStore.Supplier> suppliers() {
    return catalog.suppliers();
  }

  @PostMapping("/suppliers")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('supplier.manage')")
  CatalogStore.Supplier addSupplier(@Valid @RequestBody SupplierForm body) {
    return catalog.addSupplier(body.input());
  }

  @PutMapping("/suppliers/{id}")
  @PreAuthorize("hasAuthority('supplier.manage')")
  CatalogStore.Supplier updateSupplier(
      @PathVariable long id, @Valid @RequestBody SupplierForm body) {
    return catalog.updateSupplier(id, body.version(), body.input());
  }

  @GetMapping("/stock-locations")
  @PreAuthorize("hasAnyAuthority('settings.manage', 'medicine.view')")
  List<CatalogStore.Location> locations() {
    return catalog.locations();
  }
}
