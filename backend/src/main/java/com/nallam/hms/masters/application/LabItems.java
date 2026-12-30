package com.nallam.hms.masters.application;

import com.nallam.hms.masters.api.LabItemCatalog;
import com.nallam.hms.masters.domain.MasterError;
import com.nallam.hms.masters.domain.MasterRules;
import com.nallam.hms.masters.infrastructure.CatalogStore;
import com.nallam.hms.masters.infrastructure.LabItemStore;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The lab's item list and the kits each test uses (K11 §10, 07-lab-part2 slice L3a). */
@Service
public class LabItems implements LabItemCatalog {

  private static final Set<String> KINDS =
      Set.of("REAGENT", "CARTRIDGE", "CARD", "STRIP", "QC", "TUBE");
  private static final Set<String> STORAGE = Set.of("ROOM", "COLD", "FROZEN");
  private static final Set<String> CONTAINERS = Set.of("EDTA", "PLAIN", "FLUORIDE", "URINE");
  private static final int MAX_LEVEL = 100_000;
  private static final int MAX_KITS = 10;
  private static final BigDecimal MAX_PER_TEST = new BigDecimal("100");

  private final LabItemStore store;
  private final CatalogStore items;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  LabItems(
      LabItemStore store,
      CatalogStore items,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.items = items;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public List<LabItem> labItems() {
    return store.all();
  }

  @Override
  @Transactional(readOnly = true)
  public List<Kit> kits() {
    return store.kits();
  }

  @Transactional
  public List<LabItem> add(LabItem in) {
    LabItem i = clean(in);
    String key = MasterRules.itemKey(i.name(), null);
    if (items.itemKeyTaken(key, null)) {
      throw new ConflictException(MasterError.NAME_TAKEN, i.name());
    }
    long id = items.insertItem(row(i, 0, 0), key, now(), currentUser.id());
    store.save(with(i, id));
    audit.record("LAB_ITEM_SAVED", "ITEM", Long.toString(id), Map.of("name", i.name()));
    return store.all();
  }

  @Transactional
  public List<LabItem> change(long id, int version, LabItem in) {
    LabItem before = find(id);
    LabItem i = clean(in);
    if (!before.kind().equals(i.kind()) || !before.unit().equals(i.unit())) {
      throw problem(
          "The kind and unit cannot change once an item exists; stop it and add a new one");
    }
    String key = MasterRules.itemKey(i.name(), null);
    if (items.itemKeyTaken(key, id)) {
      throw new ConflictException(MasterError.NAME_TAKEN, i.name());
    }
    if (!items.updateItem(id, version, row(i, id, version), key, now(), currentUser.id())) {
      throw new ConflictException(MasterError.CHANGED);
    }
    store.save(with(i, id));
    audit.record(
        "LAB_ITEM_SAVED",
        "ITEM",
        Long.toString(id),
        Map.of("name", i.name(), "askLevel", i.askLevel(), "keepLevel", i.keepLevel()));
    return store.all();
  }

  /** Items are stopped, never deleted; the stock left in the lab is still used up. */
  @Transactional
  public List<LabItem> setActive(long id, int version, boolean active) {
    find(id);
    if (!items.setItemActive(id, version, active, now(), currentUser.id())) {
      throw new ConflictException(MasterError.CHANGED);
    }
    audit.record("LAB_ITEM_SAVED", "ITEM", Long.toString(id), Map.of("active", active));
    return store.all();
  }

  @Transactional
  public List<Kit> setKits(long tariffId, List<Kit> in) {
    if (!store.isTest(tariffId)) {
      throw new NotFoundException(MasterError.NOT_FOUND);
    }
    if (in.size() > MAX_KITS) {
      throw problem("A test uses at most " + MAX_KITS + " items");
    }
    List<LabItem> all = store.all();
    Set<Long> seen = new HashSet<>();
    for (Kit k : in) {
      LabItem i =
          all.stream()
              .filter(x -> x.id() == k.itemId() && x.active())
              .findFirst()
              .orElseThrow(() -> problem("Choose an active lab item"));
      if ("TUBE".equals(i.kind()) || "QC".equals(i.kind())) {
        throw problem(i.name() + " is counted by itself; choose a reagent, card or strip");
      }
      if (!seen.add(k.itemId())) {
        throw problem(i.name() + " is on the list twice");
      }
      if (k.qty() == null
          || k.qty().signum() <= 0
          || k.qty().compareTo(MAX_PER_TEST) > 0
          || k.qty().stripTrailingZeros().scale() > 2) {
        throw problem(i.name() + ": enter how many units one test uses (up to 2 decimals)");
      }
    }
    store.replaceKits(tariffId, in);
    audit.record(
        "LAB_TEST_KITS_SET",
        "LAB_TEST",
        Long.toString(tariffId),
        Map.of("kits", in.stream().map(k -> k.itemId() + " x " + k.qty()).toList()));
    return store.kits().stream().filter(k -> k.tariffId() == tariffId).toList();
  }

  private LabItem find(long id) {
    return store.all().stream()
        .filter(i -> i.id() == id)
        .findFirst()
        .orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
  }

  private static LabItem clean(LabItem in) {
    String name = MasterRules.text(in.name());
    String unit = MasterRules.text(in.unit());
    String label = MasterRules.text(in.packLabel());
    boolean tube = "TUBE".equals(in.kind());
    require(name != null, "Enter the item name");
    require(in.kind() != null && KINDS.contains(in.kind()), "Choose what kind of item it is");
    require(unit != null, "Enter the unit, for example test or tube");
    require(label != null, "Enter the pack name, for example kit or box");
    require(in.packSize() >= 1 && in.packSize() <= 5000, "Units per pack: 1 to 5,000");
    require(
        in.storage() != null && STORAGE.contains(in.storage()), "Choose how the item is stored");
    require(
        in.openDays() == null || in.openDays() >= 1 && in.openDays() <= 730,
        "Days after opening: 1 to 730, or empty");
    require(in.askLevel() >= 0 && in.keepLevel() <= MAX_LEVEL, "Check the stock levels");
    require(in.keepLevel() > in.askLevel(), "Keep in lab must be more than ask for more at");
    require(in.storeMin() >= 0 && in.storeMin() <= MAX_LEVEL, "Check the store minimum");
    require(MasterRules.gst(in.gstPct()), "Choose the GST rate");
    require(
        !tube || in.container() != null && CONTAINERS.contains(in.container()),
        "Choose which tube it is");
    return new LabItem(
        0,
        null,
        name,
        in.kind(),
        unit,
        label,
        in.packSize(),
        in.storage(),
        in.openDays(),
        in.askLevel(),
        in.keepLevel(),
        in.storeMin(),
        in.gstPct(),
        tube ? in.container() : null,
        true,
        0);
  }

  private static LabItem with(LabItem i, long id) {
    return new LabItem(
        id,
        i.code(),
        i.name(),
        i.kind(),
        i.unit(),
        i.packLabel(),
        i.packSize(),
        i.storage(),
        i.openDays(),
        i.askLevel(),
        i.keepLevel(),
        i.storeMin(),
        i.gstPct(),
        i.container(),
        i.active(),
        i.version());
  }

  private static CatalogStore.Item row(LabItem i, long id, int version) {
    return new CatalogStore.Item(
        id,
        null,
        "LAB",
        i.name(),
        null,
        null,
        null,
        null,
        null,
        "Lab",
        i.unit(),
        i.packSize() + " / " + i.packLabel(),
        i.packLabel(),
        i.packSize(),
        null,
        i.gstPct(),
        BigDecimal.valueOf(i.storeMin()),
        BigDecimal.valueOf(i.storeMin()),
        switch (i.storage()) {
          case "COLD" -> "2–8 °C";
          case "FROZEN" -> "Frozen";
          default -> "Room temperature";
        },
        null,
        true,
        version);
  }

  private static void require(boolean ok, String problem) {
    if (!ok) {
      throw problem(problem);
    }
  }

  private static BusinessRuleException problem(String text) {
    return new BusinessRuleException(MasterError.LAB_ITEM, text);
  }

  private LocalDateTime now() {
    return LocalDateTime.now(clock);
  }
}
