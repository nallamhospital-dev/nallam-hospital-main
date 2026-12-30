package com.nallam.hms.masters.web;

import com.nallam.hms.masters.api.LabItemCatalog.Kit;
import com.nallam.hms.masters.api.LabItemCatalog.LabItem;
import com.nallam.hms.masters.application.LabItems;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Lab items and kits per test (docs/modules/07-lab-part2.md §9, slice L3a). */
@RestController
@RequestMapping("/api/v1/lab")
class LabItemController {

  /** {@code version} only for a change; a new item has none. */
  record ItemForm(
      Integer version,
      @Size(max = 120) String name,
      @Size(max = 10) String kind,
      @Size(max = 20) String unit,
      @Size(max = 12) String packLabel,
      int packSize,
      @Size(max = 8) String storage,
      Integer openDays,
      int askLevel,
      int keepLevel,
      int storeMin,
      BigDecimal gstPct,
      @Size(max = 12) String container) {

    LabItem item() {
      return new LabItem(
          0,
          null,
          name,
          kind,
          unit,
          packLabel,
          packSize,
          storage,
          openDays,
          askLevel,
          keepLevel,
          storeMin,
          gstPct,
          container,
          true,
          version == null ? 0 : version);
    }
  }

  record ActiveForm(int version, boolean active) {}

  record KitForm(long itemId, @NotNull BigDecimal qty) {}

  record KitsForm(@NotNull @Size(max = 20) List<@Valid KitForm> kits) {}

  private final LabItems items;

  LabItemController(LabItems items) {
    this.items = items;
  }

  @GetMapping("/items")
  @PreAuthorize("hasAnyAuthority('lab.kits', 'labtest.view')")
  List<LabItem> list() {
    return items.labItems();
  }

  @PostMapping("/items")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('labtest.manage')")
  List<LabItem> add(@Valid @RequestBody ItemForm f) {
    return items.add(f.item());
  }

  @PutMapping("/items/{id}")
  @PreAuthorize("hasAuthority('labtest.manage')")
  List<LabItem> change(@PathVariable long id, @Valid @RequestBody ItemForm f) {
    return items.change(id, f.version(), f.item());
  }

  @PostMapping("/items/{id}/active")
  @PreAuthorize("hasAuthority('labtest.manage')")
  List<LabItem> active(@PathVariable long id, @RequestBody ActiveForm f) {
    return items.setActive(id, f.version(), f.active());
  }

  @GetMapping("/tests/{id}/kits")
  @PreAuthorize("hasAuthority('labtest.view')")
  List<Kit> kits(@PathVariable long id) {
    return items.kits().stream().filter(k -> k.tariffId() == id).toList();
  }

  @PutMapping("/tests/{id}/kits")
  @PreAuthorize("hasAuthority('labtest.manage')")
  List<Kit> setKits(@PathVariable long id, @Valid @RequestBody KitsForm f) {
    return items.setKits(id, f.kits().stream().map(k -> new Kit(id, k.itemId(), k.qty())).toList());
  }
}
