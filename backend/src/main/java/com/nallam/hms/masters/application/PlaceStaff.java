package com.nallam.hms.masters.application;

import com.nallam.hms.masters.domain.MasterError;
import com.nallam.hms.masters.infrastructure.CatalogStore;
import com.nallam.hms.masters.infrastructure.PlaceStaffStore;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Place staff (D-046): the Super Admin says who works at each place, so a ward asks for and uses
 * stock only for its own shelf (K09 §4). The store and the pharmacy are run by their roles.
 */
@Service
public class PlaceStaff {

  /** Only people who may ask the store for stock can be staff of a place. */
  static final String MEMBER_PERMISSION = "stock.request";

  public record Person(long id, String name) {}

  private final PlaceStaffStore store;
  private final CatalogStore catalog;
  private final UserNames userNames;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  PlaceStaff(
      PlaceStaffStore store,
      CatalogStore catalog,
      UserNames userNames,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.catalog = catalog;
    this.userNames = userNames;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<Person> members(long locationId) {
    place(locationId);
    List<Long> ids = store.members(locationId);
    Map<Long, String> names = ids.isEmpty() ? Map.of() : userNames.of(ids);
    return ids.stream().map(id -> new Person(id, names.getOrDefault(id, ""))).toList();
  }

  @Transactional(readOnly = true)
  public List<Person> candidates() {
    return userNames.holding(MEMBER_PERMISSION).entrySet().stream()
        .map(e -> new Person(e.getKey(), e.getValue()))
        .toList();
  }

  @Transactional
  public List<Person> add(long locationId, long userId) {
    CatalogStore.Location place = place(locationId);
    if (!userNames.holding(MEMBER_PERMISSION).containsKey(userId)) {
      throw new BusinessRuleException(MasterError.PLACE_STAFF);
    }
    if (store.add(locationId, userId, LocalDateTime.now(clock), currentUser.id())) {
      audit.record(
          "PLACE_STAFF_ADDED",
          "STOCK_LOCATION",
          Long.toString(locationId),
          Map.of("place", place.code(), "userId", userId));
    }
    return members(locationId);
  }

  @Transactional
  public List<Person> remove(long locationId, long userId) {
    CatalogStore.Location place = place(locationId);
    if (store.remove(locationId, userId)) {
      audit.record(
          "PLACE_STAFF_REMOVED",
          "STOCK_LOCATION",
          Long.toString(locationId),
          Map.of("place", place.code(), "userId", userId));
    }
    return members(locationId);
  }

  private CatalogStore.Location place(long id) {
    return catalog.locations().stream()
        .filter(l -> l.id() == id && !"TRANSIT".equals(l.type()))
        .findFirst()
        .orElseThrow(NotFoundException::new);
  }
}
