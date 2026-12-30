package com.nallam.hms.masters.api;

import java.math.BigDecimal;
import java.util.List;

/** Lab items (reagents, cards, strips, QC, tubes) and which test uses how many, read-only. */
public interface LabItemCatalog {

  /**
   * @param kind REAGENT, CARTRIDGE, CARD, STRIP, QC or TUBE
   * @param openDays usable for so many days once opened; null when opening does not matter
   * @param askLevel ask the store for more at this many units in the lab
   * @param keepLevel fill up to this many units
   * @param container the tube type, for kind TUBE only
   */
  record LabItem(
      long id,
      String code,
      String name,
      String kind,
      String unit,
      String packLabel,
      int packSize,
      String storage,
      Integer openDays,
      int askLevel,
      int keepLevel,
      int storeMin,
      BigDecimal gstPct,
      String container,
      boolean active,
      int version) {}

  record Kit(long tariffId, long itemId, BigDecimal qty) {}

  /** Every lab item, stopped ones too, by name. */
  List<LabItem> labItems();

  /** What one test of each kind uses. */
  List<Kit> kits();
}
