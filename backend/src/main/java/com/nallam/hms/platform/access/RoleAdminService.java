package com.nallam.hms.platform.access;

import com.nallam.hms.platform.access.AccessDtos.Responsibility;
import com.nallam.hms.platform.access.AccessDtos.ResponsibilityGroup;
import com.nallam.hms.platform.access.AccessDtos.RoleRequest;
import com.nallam.hms.platform.access.AccessDtos.RoleView;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.CommonError;
import com.nallam.hms.platform.api.error.ConflictException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.error.PermissionDeniedException;
import com.nallam.hms.platform.audit.AuditAction;
import com.nallam.hms.platform.audit.AuditService;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.auth.OwnerAlert;
import com.nallam.hms.platform.user.Role;
import com.nallam.hms.platform.user.RoleRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Roles made by the Super Admin from the fixed list of responsibilities (D-027, §19). */
@Service
public class RoleAdminService {

  /** R-6: only the locked Super Admin role may hold these. */
  public static final Set<String> RESERVED =
      Set.of("roles.manage", "settings.manage", "network.manage");

  /** The order the groups appear on the role form; a module's new group goes last. */
  static final List<String> GROUP_ORDER =
      List.of(
          "Patients",
          "Billing and cash",
          "Pharmacy",
          "Store",
          "Lab and MRD",
          "OP / IP / clinical",
          "Services and packages",
          "Platform");

  private static final String ENTITY = "ROLE";
  private static final String PLATFORM_GROUP = "Platform";
  private static final Logger log = LoggerFactory.getLogger(RoleAdminService.class);

  private final RoleRepository roles;
  private final JdbcClient jdbc;
  private final AuditService audit;
  private final ApplicationEventPublisher events;
  private final EntityManager entities;

  RoleAdminService(
      RoleRepository roles,
      JdbcClient jdbc,
      AuditService audit,
      ApplicationEventPublisher events,
      EntityManager entities) {
    this.entities = entities;
    this.roles = roles;
    this.jdbc = jdbc;
    this.audit = audit;
    this.events = events;
  }

  @Transactional(readOnly = true)
  public List<ResponsibilityGroup> catalogue() {
    Map<String, List<Responsibility>> byGroup = new LinkedHashMap<>();
    GROUP_ORDER.forEach(group -> byGroup.put(group, new ArrayList<>()));
    jdbc.sql("SELECT code, group_name, description FROM permissions ORDER BY code")
        .query(
            (rs, row) -> {
              byGroup
                  .computeIfAbsent(rs.getString("group_name"), g -> new ArrayList<>())
                  .add(new Responsibility(rs.getString("code"), rs.getString("description")));
              return null;
            })
        .list();
    return byGroup.entrySet().stream()
        .filter(e -> !e.getValue().isEmpty())
        .map(e -> new ResponsibilityGroup(e.getKey(), List.copyOf(e.getValue())))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<RoleView> list() {
    Map<Long, Long> activeUsers = new HashMap<>();
    jdbc.sql("SELECT role_id, COUNT(*) n FROM users WHERE status <> 'DISABLED' GROUP BY role_id")
        .query((rs, row) -> activeUsers.put(rs.getLong("role_id"), rs.getLong("n")))
        .list();
    return roles.findAll().stream()
        .sorted(
            (a, b) ->
                a.isLocked() != b.isLocked()
                    ? Boolean.compare(b.isLocked(), a.isLocked())
                    : a.getName().compareToIgnoreCase(b.getName()))
        .map(role -> view(role, activeUsers.getOrDefault(role.getId(), 0L)))
        .toList();
  }

  @Transactional
  public RoleView create(AuthenticatedUser me, RoleRequest request, InetAddress client) {
    Set<String> wanted = checkedResponsibilities(me, request.responsibilities());
    requireFreeName(request.name(), null);
    Role role =
        roles.saveAndFlush(
            Role.create(
                codeFor(request.name()),
                request.name(),
                request.description(),
                request.needsTwoStep()));
    writeResponsibilities(role.getId(), wanted);
    Map<String, Object> details = new HashMap<>();
    details.put("name", role.getName());
    details.put("responsibilities", wanted);
    details.put("needsTwoStep", role.isNeedsTwoStep());
    record(me, AuditAction.ROLE_CREATED, role, details, client);
    alertOnPlatformGain(me, role, wanted);
    log.info("Role created roleId={} by userId={}", role.getId(), me.userId());
    return view(role, 0);
  }

  @Transactional
  public RoleView update(AuthenticatedUser me, long id, RoleRequest request, InetAddress client) {
    Role role = editable(id, request.version());
    Set<String> wanted = checkedResponsibilities(me, request.responsibilities());
    requireFreeName(request.name(), role.getId());
    Set<String> before = new TreeSet<>(roles.permissionCodes(role.getId()));
    String nameBefore = role.getName();
    boolean twoStepBefore = role.isNeedsTwoStep();

    role.rename(request.name(), request.description());
    role.setNeedsTwoStep(request.needsTwoStep());
    writeResponsibilities(role.getId(), wanted);
    // Ticks live in another table and do not dirty this row; the version must still move so open
    // sessions re-read the role (R-7).
    entities.lock(role, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
    roles.flush();

    Set<String> added = new TreeSet<>(wanted);
    added.removeAll(before);
    Set<String> removed = new TreeSet<>(before);
    removed.removeAll(wanted);
    Map<String, Object> details = new HashMap<>();
    details.put("added", added);
    details.put("removed", removed);
    if (!nameBefore.equals(role.getName())) {
      details.put("nameBefore", nameBefore);
      details.put("nameAfter", role.getName());
    }
    if (twoStepBefore != role.isNeedsTwoStep()) {
      details.put("needsTwoStepBefore", twoStepBefore);
      details.put("needsTwoStepAfter", role.isNeedsTwoStep());
    }
    record(me, AuditAction.ROLE_UPDATED, role, details, client);
    alertOnPlatformGain(me, role, added);
    log.info(
        "Role updated roleId={} added={} removed={} by userId={}",
        role.getId(),
        added.size(),
        removed.size(),
        me.userId());
    return view(role, activeUsersOf(role.getId()));
  }

  @Transactional
  public RoleView setActive(
      AuthenticatedUser me, long id, boolean active, int version, InetAddress client) {
    Role role = editable(id, version);
    if (role.isActive() == active) {
      return view(role, activeUsersOf(role.getId()));
    }
    if (!active) {
      List<String> holders =
          jdbc.sql(
                  "SELECT username FROM users WHERE role_id = :role AND status <> 'DISABLED'"
                      + " ORDER BY username")
              .param("role", role.getId())
              .query(String.class)
              .list();
      if (!holders.isEmpty()) {
        throw new BusinessRuleException(AccessError.ROLE_IN_USE, String.join(", ", holders));
      }
    }
    role.setActive(active);
    roles.flush();
    record(
        me,
        active ? AuditAction.ROLE_ENABLED : AuditAction.ROLE_DISABLED,
        role,
        Map.of("name", role.getName()),
        client);
    log.info("Role switched {} roleId={} by userId={}", active ? "on" : "off", id, me.userId());
    return view(role, activeUsersOf(role.getId()));
  }

  /** The current responsibilities of a role, read from the database (never from the session). */
  @Transactional(readOnly = true)
  public Set<String> responsibilitiesOf(long roleId) {
    return new TreeSet<>(roles.permissionCodes(roleId));
  }

  private Role editable(long id, Integer version) {
    Role role = roles.findById(id).orElseThrow(NotFoundException::new);
    if (role.isLocked()) {
      throw new BusinessRuleException(AccessError.ROLE_LOCKED);
    }
    if (version == null || version != role.getVersion()) {
      throw new ConflictException(CommonError.STALE_VERSION);
    }
    return role;
  }

  private Set<String> checkedResponsibilities(AuthenticatedUser me, Set<String> requested) {
    Set<String> wanted = new TreeSet<>();
    requested.forEach(code -> wanted.add(code.strip()));
    if (wanted.isEmpty()) {
      throw new BusinessRuleException(AccessError.ROLE_EMPTY);
    }
    Set<String> known =
        new TreeSet<>(jdbc.sql("SELECT code FROM permissions").query(String.class).list());
    Set<String> unknown = new TreeSet<>(wanted);
    unknown.removeAll(known);
    if (!unknown.isEmpty()) {
      throw new BusinessRuleException(
          AccessError.RESPONSIBILITY_UNKNOWN, String.join(", ", unknown));
    }
    Set<String> reserved = new TreeSet<>(wanted);
    reserved.retainAll(RESERVED);
    if (!reserved.isEmpty()) {
      throw new BusinessRuleException(
          AccessError.RESPONSIBILITY_RESERVED, String.join(", ", reserved));
    }
    if (!responsibilitiesOf(me.roleId()).containsAll(wanted)) {
      throw new PermissionDeniedException(AccessError.ROLE_ABOVE_YOURS);
    }
    return wanted;
  }

  private void requireFreeName(String name, Long exceptId) {
    roles
        .findByNameKey(Role.nameKeyOf(name))
        .filter(other -> !other.getId().equals(exceptId))
        .ifPresent(
            other -> {
              throw new ConflictException(AccessError.ROLE_NAME_TAKEN);
            });
  }

  /** A stable code from the name ("Night Pharmacy" → NIGHT_PHARMACY); never shown or changed. */
  private String codeFor(String name) {
    String base =
        name.strip()
            .toUpperCase(Locale.ROOT)
            .replaceAll("[^A-Z0-9]+", "_")
            .replaceAll("^_+|_+$", "");
    if (base.isEmpty() || !Character.isLetter(base.charAt(0))) {
      base = "ROLE_" + base;
    }
    base = base.length() > 28 ? base.substring(0, 28) : base;
    String code = base;
    for (int n = 2; roles.findByCode(code).isPresent(); n++) {
      code = base + "_" + n;
    }
    return code;
  }

  private void writeResponsibilities(long roleId, Set<String> codes) {
    jdbc.sql("DELETE FROM role_permissions WHERE role_id = :role").param("role", roleId).update();
    jdbc.sql(
            "INSERT INTO role_permissions (role_id, permission_id)"
                + " SELECT :role, id FROM permissions WHERE code IN (:codes)")
        .param("role", roleId)
        .param("codes", codes)
        .update();
  }

  private void alertOnPlatformGain(AuthenticatedUser me, Role role, Set<String> gained) {
    if (gained.isEmpty()) {
      return;
    }
    Set<String> platform =
        new TreeSet<>(
            jdbc.sql("SELECT code FROM permissions WHERE group_name = :group AND code IN (:codes)")
                .param("group", PLATFORM_GROUP)
                .param("codes", gained)
                .query(String.class)
                .list());
    if (!platform.isEmpty()) {
      events.publishEvent(
          new OwnerAlert.RoleGainedPlatformResponsibility(
              me.userId(), role.getId(), Set.copyOf(platform)));
    }
  }

  private long activeUsersOf(long roleId) {
    return jdbc.sql("SELECT COUNT(*) FROM users WHERE role_id = :role AND status <> 'DISABLED'")
        .param("role", roleId)
        .query(Long.class)
        .single();
  }

  private RoleView view(Role role, long activeUsers) {
    return new RoleView(
        role.getId(),
        role.getCode(),
        role.getName(),
        role.getDescription(),
        role.isActive(),
        role.isLocked(),
        role.isNeedsTwoStep(),
        roles.permissionCodes(role.getId()),
        activeUsers,
        role.getVersion());
  }

  private void record(
      AuthenticatedUser me,
      AuditAction action,
      Role role,
      Map<String, ?> details,
      InetAddress client) {
    audit.record(
        new AuditService.Entry(
            action,
            ENTITY,
            role.getId().toString(),
            me.userId(),
            details,
            client.getHostAddress(),
            me.workstationId()));
  }
}
