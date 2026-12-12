package com.nallam.hms.masters.application;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.nallam.hms.masters.domain.MasterError;
import com.nallam.hms.masters.domain.MasterRules;
import com.nallam.hms.masters.infrastructure.ClinicalStore;
import com.nallam.hms.masters.infrastructure.TariffStore;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Departments, doctors, service tariff and beds (the demo's "Doctors, Beds & Tariff"). Every price
 * goes through {@link TariffStore}, so consultation fees and bed rates keep a history like any
 * service rate (D-036).
 */
@Service
public class ClinicalMastersService {

  /** The service-tariff categories the owner may pick, with their charge group (demo CATS). */
  public static final Map<String, String> SERVICE_CATEGORIES =
      Map.of(
          "INVESTIGATION", "INVESTIGATION",
          "PROCEDURE", "PROCEDURE",
          "OT", "PROCEDURE",
          "NURSING_SERVICE", "SERVICE",
          "OTHER", "SERVICE");

  public static final String CONSULT_PERMISSION = "op.consult";

  public record DepartmentView(long id, String code, String name, boolean active, int version) {}

  public record DoctorView(
      long id,
      Long userId,
      String userName,
      long departmentId,
      String departmentName,
      String name,
      String qualification,
      String registrationNo,
      String room,
      String phone,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal feeNew,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal feeRevisit,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal ipVisitFee,
      List<Integer> days,
      LocalTime start,
      LocalTime end,
      boolean active,
      int version) {}

  public record DoctorInput(
      String name,
      long departmentId,
      String qualification,
      String registrationNo,
      String room,
      String phone,
      BigDecimal feeNew,
      BigDecimal feeRevisit,
      BigDecimal ipVisitFee,
      Set<Integer> days,
      LocalTime start,
      LocalTime end,
      Long userId,
      boolean active) {}

  public record ServiceView(
      long id,
      String code,
      String name,
      String category,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal rate,
      String unit,
      boolean opAllowed,
      boolean ipAllowed,
      boolean nonPayable,
      boolean active,
      int version) {}

  public record ServiceInput(
      String code,
      String name,
      String category,
      BigDecimal rate,
      String unit,
      boolean opAllowed,
      boolean ipAllowed,
      boolean nonPayable,
      boolean active,
      String reason) {}

  public record PriceChange(
      int version,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal oldRate,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal newRate,
      String reason,
      LocalDateTime changedAt,
      String changedBy) {}

  public record BedCategoryView(
      String code,
      String label,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal bedRate,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal nursingRate,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal suggestedAdvance,
      long activeBeds) {}

  public record BedCategoryInput(
      String code, BigDecimal bedRate, BigDecimal nursingRate, BigDecimal suggestedAdvance) {}

  public record BedView(long id, String code, boolean active) {}

  public record WardView(
      long id,
      String code,
      String name,
      String category,
      String floor,
      boolean active,
      int version,
      List<BedView> beds) {}

  public record LoginChoice(long id, String name) {}

  private static final Logger log = LoggerFactory.getLogger(ClinicalMastersService.class);

  private final ClinicalStore store;
  private final TariffStore tariff;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final Clock clock;

  ClinicalMastersService(
      ClinicalStore store,
      TariffStore tariff,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      Clock clock) {
    this.store = store;
    this.tariff = tariff;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.clock = clock;
  }

  // ---- departments

  @Transactional(readOnly = true)
  public List<DepartmentView> departments() {
    return store.departments().stream()
        .map(d -> new DepartmentView(d.id(), d.code(), d.name(), d.active(), d.version()))
        .toList();
  }

  @Transactional
  public DepartmentView addDepartment(String rawCode, String rawName) {
    String code = MasterRules.code(rawCode);
    String name = MasterRules.text(rawName);
    if (store.departmentTaken("code", code, null)) {
      throw new ConflictException(MasterError.CODE_TAKEN, code);
    }
    if (store.departmentTaken("name", name, null)) {
      throw new ConflictException(MasterError.NAME_TAKEN, name);
    }
    long id = store.insertDepartment(code, name, now(), currentUser.id());
    audit.record("DEPARTMENT_SAVED", "DEPARTMENT", Long.toString(id), Map.of("code", code));
    log.info("Department added departmentId={}", id);
    return departments().stream().filter(d -> d.id() == id).findFirst().orElseThrow();
  }

  /** The code is the OP token prefix, so it never changes once saved (M-1). */
  @Transactional
  public DepartmentView updateDepartment(long id, int version, String rawName, boolean active) {
    ClinicalStore.Department before =
        store.department(id).orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
    String name = MasterRules.text(rawName);
    if (store.departmentTaken("name", name, id)) {
      throw new ConflictException(MasterError.NAME_TAKEN, name);
    }
    if (before.active() && !active && store.activeDoctorsIn(id) > 0) {
      throw new BusinessRuleException(MasterError.DEPARTMENT_IN_USE);
    }
    if (!store.updateDepartment(id, version, name, active, now(), currentUser.id())) {
      throw new ConflictException(MasterError.CHANGED);
    }
    audit.record(
        "DEPARTMENT_SAVED",
        "DEPARTMENT",
        Long.toString(id),
        Map.of("code", before.code(), "active", active));
    log.info("Department updated departmentId={} active={}", id, active);
    return departments().stream().filter(d -> d.id() == id).findFirst().orElseThrow();
  }

  // ---- doctors

  @Transactional(readOnly = true)
  public List<DoctorView> doctors() {
    List<ClinicalStore.Doctor> all = store.doctors();
    Map<Long, String> departments =
        store.departments().stream()
            .collect(
                Collectors.toMap(ClinicalStore.Department::id, ClinicalStore.Department::name));
    Set<Long> priceIds = new java.util.HashSet<>();
    Set<Long> logins = new java.util.HashSet<>();
    for (ClinicalStore.Doctor d : all) {
      priceIds.add(d.feeNewTariffId());
      priceIds.add(d.feeRevisitTariffId());
      priceIds.add(d.ipVisitTariffId());
      if (d.userId() != null) {
        logins.add(d.userId());
      }
    }
    Map<Long, BigDecimal> prices =
        tariff.byIds(priceIds).stream()
            .collect(Collectors.toMap(TariffStore.Row::id, TariffStore.Row::rate));
    Map<Long, String> names = userNames.of(logins);
    Map<Long, List<ClinicalStore.Schedule>> schedules = store.schedules();
    return all.stream()
        .map(
            d -> {
              List<ClinicalStore.Schedule> days = schedules.getOrDefault(d.id(), List.of());
              return new DoctorView(
                  d.id(),
                  d.userId(),
                  d.userId() == null ? null : names.get(d.userId()),
                  d.departmentId(),
                  departments.get(d.departmentId()),
                  d.name(),
                  d.qualification(),
                  d.registrationNo(),
                  d.room(),
                  d.phone(),
                  prices.get(d.feeNewTariffId()),
                  prices.get(d.feeRevisitTariffId()),
                  prices.get(d.ipVisitTariffId()),
                  days.stream().map(ClinicalStore.Schedule::weekday).toList(),
                  days.isEmpty() ? null : days.getFirst().start(),
                  days.isEmpty() ? null : days.getFirst().end(),
                  d.active(),
                  d.version());
            })
        .toList();
  }

  /** Accounts that may be linked to a doctor: staff whose role can consult. */
  @Transactional(readOnly = true)
  public List<LoginChoice> doctorLogins() {
    return userNames.holding(CONSULT_PERMISSION).entrySet().stream()
        .map(e -> new LoginChoice(e.getKey(), e.getValue()))
        .toList();
  }

  @Transactional
  public DoctorView addDoctor(DoctorInput in) {
    ClinicalStore.DoctorFields f = doctorFields(in, null);
    LocalDateTime at = now();
    long by = currentUser.id();
    BigDecimal feeNew = MasterRules.rate(in.feeNew());
    BigDecimal feeRevisit = MasterRules.rate(in.feeRevisit());
    BigDecimal ipVisit = MasterRules.rate(in.ipVisitFee());
    // The fee rows need the doctor's id in their code, so they get a unique placeholder first.
    String tmp =
        "CON-T"
            + java.util
                .UUID
                .randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 16)
                .toUpperCase(java.util.Locale.ROOT);
    long newId =
        tariff.insert(tmp + "N", consultation(f.name(), "new visit", feeNew), null, at, by);
    long revisitId =
        tariff.insert(tmp + "R", consultation(f.name(), "revisit", feeRevisit), null, at, by);
    long ipId = tariff.insert(tmp + "I", consultation(f.name(), "IP visit", ipVisit), null, at, by);
    long id = store.insertDoctor(f, newId, revisitId, ipId, at, by);
    renameFeeCodes(id, newId, revisitId, ipId);
    store.replaceSchedule(id, schedule(in));
    audit.record(
        "DOCTOR_SAVED",
        "DOCTOR",
        Long.toString(id),
        Map.of(
            "feeNew",
            money(feeNew),
            "feeRevisit",
            money(feeRevisit),
            "ipVisitFee",
            money(ipVisit)));
    log.info("Doctor added doctorId={}", id);
    return doctor(id);
  }

  @Transactional
  public DoctorView updateDoctor(long id, int version, DoctorInput in) {
    ClinicalStore.Doctor before =
        store.doctor(id).orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
    ClinicalStore.DoctorFields f = doctorFields(in, id);
    LocalDateTime at = now();
    long by = currentUser.id();
    if (!store.updateDoctor(id, version, f, at, by)) {
      throw new ConflictException(MasterError.CHANGED);
    }
    Map<String, Object> details = new LinkedHashMap<>();
    fee(details, "feeNew", before.feeNewTariffId(), f.name(), "new visit", in.feeNew(), at, by);
    fee(
        details,
        "feeRevisit",
        before.feeRevisitTariffId(),
        f.name(),
        "revisit",
        in.feeRevisit(),
        at,
        by);
    fee(
        details,
        "ipVisitFee",
        before.ipVisitTariffId(),
        f.name(),
        "IP visit",
        in.ipVisitFee(),
        at,
        by);
    store.replaceSchedule(id, schedule(in));
    details.put("active", f.active());
    audit.record("DOCTOR_SAVED", "DOCTOR", Long.toString(id), details);
    log.info("Doctor updated doctorId={} active={}", id, f.active());
    return doctor(id);
  }

  // ---- service tariff

  @Transactional(readOnly = true)
  public List<ServiceView> services() {
    return tariff.inCategories(SERVICE_CATEGORIES.keySet()).stream()
        .map(ClinicalMastersService::service)
        .toList();
  }

  @Transactional
  public ServiceView addService(ServiceInput in) {
    String code = MasterRules.code(in.code());
    if (MasterRules.reservedCode(code)) {
      throw new BusinessRuleException(MasterError.CODE_RESERVED);
    }
    if (tariff.codeTaken(code)) {
      throw new ConflictException(MasterError.CODE_TAKEN, code);
    }
    TariffStore.Fields f = serviceFields(in);
    long id = tariff.insert(code, f, MasterRules.text(in.reason()), now(), currentUser.id());
    audit.record(
        "TARIFF_SAVED",
        "TARIFF",
        Long.toString(id),
        Map.of("code", code, "newRate", money(f.rate())));
    log.info("Service added tariffId={} code={} rate={}", id, code, money(f.rate()));
    return service(tariff.find(id).orElseThrow());
  }

  /** The code stays as saved; a new rate is kept with the old one in the history (M-2). */
  @Transactional
  public ServiceView updateService(long id, int version, ServiceInput in) {
    TariffStore.Row before =
        tariff.find(id).orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
    if (!SERVICE_CATEGORIES.containsKey(before.category())) {
      throw new NotFoundException(MasterError.NOT_FOUND);
    }
    TariffStore.Fields f = serviceFields(in);
    BigDecimal old =
        tariff
            .update(id, version, f, MasterRules.text(in.reason()), now(), currentUser.id())
            .orElseThrow(() -> new ConflictException(MasterError.CHANGED));
    audit.record(
        "TARIFF_SAVED",
        "TARIFF",
        Long.toString(id),
        Map.of(
            "code",
            before.code(),
            "oldRate",
            money(old),
            "newRate",
            money(f.rate()),
            "active",
            f.active()));
    log.info(
        "Service updated tariffId={} code={} oldRate={} newRate={} active={}",
        id,
        before.code(),
        money(old),
        money(f.rate()),
        f.active());
    return service(tariff.find(id).orElseThrow());
  }

  @Transactional(readOnly = true)
  public List<PriceChange> priceHistory(long tariffId) {
    tariff.find(tariffId).orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
    List<TariffStore.Change> changes = tariff.history(tariffId);
    Map<Long, String> names =
        userNames.of(changes.stream().map(TariffStore.Change::changedBy).toList());
    return changes.stream()
        .map(
            c ->
                new PriceChange(
                    c.version(),
                    c.oldRate(),
                    c.newRate(),
                    c.reason(),
                    c.changedAt(),
                    names.getOrDefault(c.changedBy(), "")))
        .toList();
  }

  // ---- bed categories, wards, beds

  @Transactional(readOnly = true)
  public List<BedCategoryView> bedCategories() {
    List<ClinicalStore.BedCategory> cats = store.bedCategories();
    Set<Long> ids = new java.util.HashSet<>();
    cats.forEach(
        c -> {
          if (c.bedTariffId() != null) ids.add(c.bedTariffId());
          if (c.nursingTariffId() != null) ids.add(c.nursingTariffId());
        });
    Map<Long, BigDecimal> rates =
        tariff.byIds(ids).stream()
            .collect(Collectors.toMap(TariffStore.Row::id, TariffStore.Row::rate));
    Map<String, Long> bedsPerCategory = new HashMap<>();
    Map<Long, String> wardCategory =
        store.wards().stream()
            .collect(Collectors.toMap(ClinicalStore.Ward::id, ClinicalStore.Ward::category));
    store.beds().stream()
        .filter(ClinicalStore.Bed::active)
        .forEach(b -> bedsPerCategory.merge(wardCategory.get(b.wardId()), 1L, Long::sum));
    return cats.stream()
        .map(
            c ->
                new BedCategoryView(
                    c.code(),
                    c.label(),
                    c.bedTariffId() == null ? null : rates.get(c.bedTariffId()),
                    c.nursingTariffId() == null ? null : rates.get(c.nursingTariffId()),
                    c.suggestedAdvance(),
                    bedsPerCategory.getOrDefault(c.code(), 0L)))
        .toList();
  }

  /**
   * Saves the daily bed and nursing rates and the suggested advance. A blank leaves an unset rate
   * unset; a rate once set can be changed but not cleared, so a running stay always has a price.
   */
  @Transactional
  public List<BedCategoryView> saveBedRates(List<BedCategoryInput> inputs) {
    Map<String, BedCategoryInput> byCode =
        inputs.stream()
            .collect(Collectors.toMap(BedCategoryInput::code, Function.identity(), (a, b) -> b));
    LocalDateTime at = now();
    long by = currentUser.id();
    List<String> changed = new ArrayList<>();
    for (ClinicalStore.BedCategory c : store.bedCategoriesForUpdate()) {
      BedCategoryInput in = byCode.get(c.code());
      if (in == null) {
        continue;
      }
      Long bedId =
          rate(
              c.bedTariffId(),
              "BED-" + c.code(),
              c.label() + " bed / day",
              "BED",
              in.bedRate(),
              at,
              by,
              changed);
      Long nursingId =
          rate(
              c.nursingTariffId(),
              "NUR-" + c.code(),
              c.label() + " nursing / day",
              "NURSING",
              in.nursingRate(),
              at,
              by,
              changed);
      BigDecimal advance =
          in.suggestedAdvance() == null ? null : MasterRules.rate(in.suggestedAdvance());
      if (!java.util.Objects.equals(
          advance == null ? null : advance.stripTrailingZeros(),
          c.suggestedAdvance() == null ? null : c.suggestedAdvance().stripTrailingZeros())) {
        changed.add(c.code() + ".advance");
      }
      store.setBedCategory(c.code(), bedId, nursingId, advance);
    }
    audit.record("BED_RATES_SAVED", "BED_CATEGORY", "ALL", Map.of("changed", changed));
    log.info("Bed rates saved changed={}", changed);
    return bedCategories();
  }

  @Transactional(readOnly = true)
  public List<WardView> wards() {
    Map<Long, List<BedView>> beds = new HashMap<>();
    store
        .beds()
        .forEach(
            b ->
                beds.computeIfAbsent(b.wardId(), k -> new ArrayList<>())
                    .add(new BedView(b.id(), b.code(), b.active())));
    return store.wards().stream()
        .map(
            w ->
                new WardView(
                    w.id(),
                    w.code(),
                    w.name(),
                    w.category(),
                    w.floor(),
                    w.active(),
                    w.version(),
                    beds.getOrDefault(w.id(), List.of())))
        .toList();
  }

  @Transactional
  public WardView addWard(String rawCode, String rawName, String category, String floor) {
    String code = MasterRules.code(rawCode);
    if (store.wardCodeTaken(code)) {
      throw new ConflictException(MasterError.CODE_TAKEN, code);
    }
    requireCategory(category);
    long id =
        store.insertWard(
            code,
            MasterRules.text(rawName),
            category,
            MasterRules.text(floor),
            now(),
            currentUser.id());
    audit.record("WARD_SAVED", "WARD", Long.toString(id), Map.of("code", code));
    log.info("Ward added wardId={} code={}", id, code);
    return ward(id);
  }

  @Transactional
  public WardView updateWard(
      long id, int version, String rawName, String category, String floor, boolean active) {
    ClinicalStore.Ward before =
        store.ward(id).orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
    requireCategory(category);
    if (before.active() && !active && store.activeBedsIn(id) > 0) {
      throw new BusinessRuleException(MasterError.WARD_IN_USE);
    }
    if (!store.updateWard(
        id,
        version,
        MasterRules.text(rawName),
        category,
        MasterRules.text(floor),
        active,
        now(),
        currentUser.id())) {
      throw new ConflictException(MasterError.CHANGED);
    }
    audit.record(
        "WARD_SAVED", "WARD", Long.toString(id), Map.of("code", before.code(), "active", active));
    log.info("Ward updated wardId={} active={}", id, active);
    return ward(id);
  }

  @Transactional
  public WardView addBed(long wardId, String rawCode) {
    ClinicalStore.Ward ward =
        store.ward(wardId).orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
    if (!ward.active()) {
      throw new BusinessRuleException(MasterError.WARD_INACTIVE);
    }
    String code = MasterRules.code(rawCode);
    if (store.bedCodeTaken(code)) {
      throw new ConflictException(MasterError.CODE_TAKEN, code);
    }
    long id = store.insertBed(wardId, code, now(), currentUser.id());
    audit.record("BED_SAVED", "BED", Long.toString(id), Map.of("code", code, "active", true));
    log.info("Bed added bedId={} wardId={} code={}", id, wardId, code);
    return ward(wardId);
  }

  /** Beds are never deleted; an occupied bed will be refused here once IP exists (Phase 8). */
  @Transactional
  public WardView setBedActive(long bedId, boolean active) {
    ClinicalStore.Bed bed =
        store.bed(bedId).orElseThrow(() -> new NotFoundException(MasterError.NOT_FOUND));
    if (active && !store.ward(bed.wardId()).orElseThrow().active()) {
      throw new BusinessRuleException(MasterError.WARD_INACTIVE);
    }
    store.setBedActive(bedId, active, now(), currentUser.id());
    audit.record(
        "BED_SAVED", "BED", Long.toString(bedId), Map.of("code", bed.code(), "active", active));
    log.info("Bed switched {} bedId={}", active ? "on" : "off", bedId);
    return ward(bed.wardId());
  }

  // ---- helpers

  /**
   * Audit details hold money as text: a number is read back from the JSON column as 350.0, not
   * 350.00, and the recomputed hash would no longer match (audit chain).
   */
  private static String money(BigDecimal value) {
    return value.setScale(2).toPlainString();
  }

  private LocalDateTime now() {
    return LocalDateTime.now(clock);
  }

  private ClinicalStore.DoctorFields doctorFields(DoctorInput in, Long doctorId) {
    ClinicalStore.Department dept =
        store
            .department(in.departmentId())
            .orElseThrow(() -> new BusinessRuleException(MasterError.DEPARTMENT_INACTIVE));
    if (!dept.active()) {
      throw new BusinessRuleException(MasterError.DEPARTMENT_INACTIVE);
    }
    if (in.userId() != null) {
      if (!userNames.holding(CONSULT_PERMISSION).containsKey(in.userId())) {
        throw new BusinessRuleException(MasterError.LOGIN_NOT_DOCTOR);
      }
      if (store.loginLinkedElsewhere(in.userId(), doctorId)) {
        throw new ConflictException(MasterError.LOGIN_TAKEN);
      }
    }
    MasterRules.rate(in.feeNew());
    MasterRules.rate(in.feeRevisit());
    MasterRules.rate(in.ipVisitFee());
    schedule(in);
    return new ClinicalStore.DoctorFields(
        in.userId(),
        in.departmentId(),
        MasterRules.text(in.name()),
        MasterRules.text(in.qualification()),
        MasterRules.text(in.registrationNo()),
        MasterRules.text(in.room()),
        MasterRules.text(in.phone()),
        in.active());
  }

  private static List<ClinicalStore.Schedule> schedule(DoctorInput in) {
    if (in.days() == null || in.days().isEmpty()) {
      throw new BusinessRuleException(MasterError.NO_DAYS);
    }
    if (in.start() == null || in.end() == null || !in.start().isBefore(in.end())) {
      throw new BusinessRuleException(MasterError.BAD_HOURS);
    }
    return new TreeSet<>(in.days())
        .stream().map(d -> new ClinicalStore.Schedule(d, in.start(), in.end())).toList();
  }

  private static TariffStore.Fields consultation(String doctor, String kind, BigDecimal rate) {
    String suffix = " (" + kind + ")";
    String who = doctor.length() > 90 ? doctor.substring(0, 90) : doctor;
    return new TariffStore.Fields(
        "Consultation — " + who + suffix,
        "CONSULTATION",
        "CONSULTATION",
        rate,
        "EACH",
        true,
        true,
        false,
        true);
  }

  /** Fee rows are named after the doctor's id, known only once the doctor row exists. */
  private void renameFeeCodes(long doctorId, long newId, long revisitId, long ipId) {
    tariff.rename(newId, "CON-D" + doctorId + "-NEW");
    tariff.rename(revisitId, "CON-D" + doctorId + "-REV");
    tariff.rename(ipId, "CON-D" + doctorId + "-IPV");
  }

  private void fee(
      Map<String, Object> details,
      String field,
      long tariffId,
      String doctorName,
      String kind,
      BigDecimal rate,
      LocalDateTime at,
      long by) {
    TariffStore.Row row = tariff.find(tariffId).orElseThrow();
    BigDecimal value = MasterRules.rate(rate);
    TariffStore.Fields f = consultation(doctorName, kind, value);
    tariff
        .update(tariffId, row.version(), f, null, at, by)
        .orElseThrow(() -> new ConflictException(MasterError.CHANGED));
    if (row.rate().compareTo(value) != 0) {
      details.put(field, Map.of("old", money(row.rate()), "new", money(value)));
    }
  }

  private Long rate(
      Long tariffId,
      String code,
      String name,
      String category,
      BigDecimal value,
      LocalDateTime at,
      long by,
      List<String> changed) {
    if (value == null) {
      if (tariffId != null) {
        throw new BusinessRuleException(MasterError.BED_RATE_CLEARED);
      }
      return null;
    }
    BigDecimal rate = MasterRules.rate(value);
    TariffStore.Fields f =
        new TariffStore.Fields(name, category, category, rate, "DAY", false, true, false, true);
    if (tariffId == null) {
      changed.add(code);
      return tariff.insert(code, f, null, at, by);
    }
    TariffStore.Row row = tariff.find(tariffId).orElseThrow();
    if (row.rate().compareTo(rate) != 0) {
      changed.add(code);
      tariff
          .update(tariffId, row.version(), f, null, at, by)
          .orElseThrow(() -> new ConflictException(MasterError.CHANGED));
    }
    return tariffId;
  }

  private void requireCategory(String category) {
    if (category == null || !store.categoryExists(category)) {
      throw new BusinessRuleException(MasterError.NOT_FOUND);
    }
  }

  private DoctorView doctor(long id) {
    return doctors().stream().filter(d -> d.id() == id).findFirst().orElseThrow();
  }

  private WardView ward(long id) {
    return wards().stream().filter(w -> w.id() == id).findFirst().orElseThrow();
  }

  private TariffStore.Fields serviceFields(ServiceInput in) {
    String group = SERVICE_CATEGORIES.get(in.category());
    if (group == null) {
      throw new BusinessRuleException(MasterError.NOT_FOUND);
    }
    return new TariffStore.Fields(
        MasterRules.text(in.name()),
        in.category(),
        group,
        MasterRules.rate(in.rate()),
        in.unit(),
        in.opAllowed(),
        in.ipAllowed(),
        in.nonPayable(),
        in.active());
  }

  private static ServiceView service(TariffStore.Row r) {
    return new ServiceView(
        r.id(),
        r.code(),
        r.name(),
        r.category(),
        r.rate(),
        r.unit(),
        r.opAllowed(),
        r.ipAllowed(),
        r.nonPayable(),
        r.active(),
        r.version());
  }
}
