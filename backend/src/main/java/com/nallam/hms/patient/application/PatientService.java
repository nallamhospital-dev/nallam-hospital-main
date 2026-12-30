package com.nallam.hms.patient.application;

import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientInput;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.patient.api.PatientRegistration;
import com.nallam.hms.patient.domain.PatientError;
import com.nallam.hms.patient.domain.PatientRules;
import com.nallam.hms.patient.infrastructure.PatientStore;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registration, edit, search and lookup (K04). Permissions are checked on each endpoint; this class
 * keeps the rules: one Patient ID for life, the duplicate check on the server, field names only
 * (never values) in the audit of an edit, and only ids in logs.
 */
@Service
public class PatientService implements PatientDirectory, PatientRegistration {

  public static final int PAGE_SIZE = 20;

  /** Rupees, set by the Super Admin (K04 §3); missing means no fee is taken. */
  public static final String REGISTRATION_FEE = "op.registrationFee";

  private static final int MAX_MATCHES = 5;

  public record Duplicate(PatientRow patient, boolean strong) {}

  public record Summary(long total, long registeredToday, long withAllergies) {}

  public record Page(List<PatientRow> rows, long total, int page, int size) {}

  private static final Logger log = LoggerFactory.getLogger(PatientService.class);

  private final PatientStore store;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final SettingsReader settings;
  private final Clock clock;

  PatientService(
      PatientStore store,
      NumberService numbers,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      SettingsReader settings,
      Clock clock) {
    this.store = store;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * K04 §2: registers and gives the Patient ID at once. When the same mobile, or the same name at
   * about the same age, is already registered, the person at the desk must have seen the matches
   * and said "this is someone else" ({@code differentPerson}).
   */
  @Transactional
  public PatientView register(PatientInput in, boolean differentPerson) {
    return view(insert(in, differentPerson));
  }

  @Override
  @Transactional
  public PatientRef registerPatient(PatientInput input, boolean differentPerson) {
    return ref(store.find(insert(input, differentPerson)).orElseThrow());
  }

  @Override
  @Transactional
  public boolean markRegistrationFeePaid(long patientId) {
    return store.markRegistrationFeePaid(patientId);
  }

  private long insert(PatientInput in, boolean differentPerson) {
    PatientRules.BirthDate birth = birthDate(in);
    if (!differentPerson && !duplicates(in, birth.dob(), null).isEmpty()) {
      throw new ConflictException(PatientError.POSSIBLE_DUPLICATE);
    }
    String uhid = numbers.next(NumberKey.PATIENT, businessDate.today());
    long by = currentUser.id();
    // K04 §3: patients registered while no fee is set are never charged later.
    String feeStatus =
        settings.amount(REGISTRATION_FEE).filter(fee -> fee.signum() > 0).isPresent()
            ? "DUE"
            : "NOT_APPLICABLE";
    long id =
        store.insert(
            uhid, in, birth.dob(), birth.estimated(), feeStatus, LocalDateTime.now(clock), by);
    audit.record(
        "PATIENT_REGISTERED",
        "PATIENT",
        Long.toString(id),
        Map.of("uhid", uhid, "duplicateConfirmed", differentPerson));
    log.info("Patient registered patientId={}", id);
    return id;
  }

  /** K04 §7: the Patient ID never changes; the audit keeps which fields changed, not values. */
  @Transactional
  public PatientView update(long id, int version, PatientInput in) {
    PatientStore.Stored before = store.find(id).orElseThrow(NotFoundException::new);
    PatientRules.BirthDate birth = birthDate(in);
    if (!store.update(id, version, in, birth.dob(), birth.estimated(), currentUser.id())) {
      throw new ConflictException(PatientError.CHANGED);
    }
    PatientStore.Stored after = store.find(id).orElseThrow();
    audit.record(
        "PATIENT_UPDATED", "PATIENT", Long.toString(id), Map.of("fields", changed(before, after)));
    log.info("Patient updated patientId={}", id);
    return view(after);
  }

  @Transactional(readOnly = true)
  public PatientView get(long id) {
    return view(id);
  }

  @Transactional(readOnly = true)
  public PatientView getByUhid(String uhid) {
    return view(
        store.findByUhid(uhid).orElseThrow(() -> new NotFoundException(PatientError.NOT_FOUND)));
  }

  @Transactional(readOnly = true)
  public Page search(String q, String gender, int page, String sort) {
    int safe = Math.max(0, page);
    PatientStore.Page found = store.search(q, gender, safe, PAGE_SIZE, sort);
    return new Page(found.rows(), found.total(), safe, PAGE_SIZE);
  }

  @Transactional(readOnly = true)
  public Summary summary() {
    PatientStore.Summary s = store.summary(LocalDate.now(clock));
    return new Summary(s.total(), s.today(), s.withAllergies());
  }

  /** Matches for the warning shown while typing; nothing is saved. */
  @Transactional(readOnly = true)
  public List<Duplicate> duplicates(
      String name, String mobile, LocalDate dob, Integer age, Long excludeId) {
    LocalDate today = LocalDate.now(clock);
    PatientRules.BirthDate birth = PatientRules.birthDate(dob, age, today);
    return find(name, mobile, birth == null ? null : birth.dob(), excludeId);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<PatientRef> byId(long id) {
    return store.find(id).map(this::ref);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<PatientRef> byUhid(String uhid) {
    return store.findByUhid(uhid).map(this::ref);
  }

  private List<Duplicate> duplicates(PatientInput in, LocalDate dob, Long excludeId) {
    return find(in.fullName(), in.mobile(), dob, excludeId);
  }

  private List<Duplicate> find(String name, String mobile, LocalDate dob, Long excludeId) {
    String key = PatientRules.nameKey(name);
    String phone = PatientRules.digits(mobile);
    if (key.isEmpty() && phone.isEmpty()) {
      return List.of();
    }
    LocalDate today = LocalDate.now(clock);
    List<Duplicate> found = new ArrayList<>();
    for (PatientRow p : store.sameMobileOrName(phone, key)) {
      if (excludeId != null && p.id() == excludeId) {
        continue;
      }
      boolean samePhone = !phone.isEmpty() && phone.equals(p.mobile());
      boolean sameName = PatientRules.nameKey(p.fullName()).equals(key);
      boolean sameAge = dob == null || PatientRules.sameAgeRoughly(dob, p.dob(), today);
      if (samePhone || (sameName && sameAge)) {
        found.add(new Duplicate(p, samePhone && sameName));
      }
      if (found.size() == MAX_MATCHES) {
        break;
      }
    }
    return found;
  }

  private PatientRules.BirthDate birthDate(PatientInput in) {
    PatientRules.BirthDate birth = PatientRules.birthDate(in.dob(), in.age(), LocalDate.now(clock));
    if (birth == null) {
      throw new BusinessRuleException(PatientError.BIRTH_DATE_REQUIRED);
    }
    return birth;
  }

  private PatientView view(long id) {
    return view(store.find(id).orElseThrow(NotFoundException::new));
  }

  private PatientView view(PatientStore.Stored p) {
    String by = userNames.of(Set.of(p.registeredBy())).getOrDefault(p.registeredBy(), "");
    return new PatientView(
        p.id(),
        p.uhid(),
        p.fullName(),
        p.gender(),
        p.dob(),
        p.dobEstimated(),
        PatientRules.ageOn(p.dob(), LocalDate.now(clock)),
        PatientRules.ageText(p.dob(), p.dobEstimated(), LocalDate.now(clock)),
        p.mobile(),
        p.altMobile(),
        p.email(),
        p.address(),
        p.city(),
        p.pincode(),
        p.guardianName(),
        p.bloodGroup(),
        p.allergies(),
        p.whatsappConsent(),
        p.registrationFeeStatus(),
        p.registeredAt(),
        by,
        p.version());
  }

  private PatientRef ref(PatientStore.Stored p) {
    return new PatientRef(
        p.id(),
        p.uhid(),
        p.fullName(),
        p.gender(),
        PatientRules.ageOn(p.dob(), LocalDate.now(clock)),
        PatientRules.ageText(p.dob(), p.dobEstimated(), LocalDate.now(clock)),
        p.mobile(),
        p.allergies(),
        p.registrationFeeStatus(),
        p.dob(),
        p.whatsappConsent());
  }

  private static List<String> changed(PatientStore.Stored a, PatientStore.Stored b) {
    List<String> fields = new ArrayList<>();
    diff(fields, "fullName", a.fullName(), b.fullName());
    diff(fields, "gender", a.gender(), b.gender());
    diff(fields, "dob", a.dob(), b.dob());
    diff(fields, "mobile", a.mobile(), b.mobile());
    diff(fields, "altMobile", a.altMobile(), b.altMobile());
    diff(fields, "email", a.email(), b.email());
    diff(fields, "address", a.address(), b.address());
    diff(fields, "city", a.city(), b.city());
    diff(fields, "pincode", a.pincode(), b.pincode());
    diff(fields, "guardianName", a.guardianName(), b.guardianName());
    diff(fields, "bloodGroup", a.bloodGroup(), b.bloodGroup());
    diff(fields, "allergies", a.allergies(), b.allergies());
    diff(fields, "whatsappConsent", a.whatsappConsent(), b.whatsappConsent());
    return fields;
  }

  private static void diff(List<String> fields, String name, Object a, Object b) {
    if (!Objects.equals(a, b)) {
      fields.add(name);
    }
  }
}
