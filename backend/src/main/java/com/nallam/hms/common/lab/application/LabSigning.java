package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.domain.LabVerifyRules.Policy;
import com.nallam.hms.common.lab.infrastructure.LabResultStore.Signature;
import com.nallam.hms.platform.api.security.Signatories;
import com.nallam.hms.platform.api.security.Signatories.Signatory;
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** The hospital's signing rules and the people they name. A missing setting keeps the rule on. */
@Component
class LabSigning {

  static final String VERIFY = "lab.verify";
  private static final int DEFAULT_ESCALATE_MINS = 15;

  private final SettingsReader settings;
  private final Signatories signatories;
  private final UserNames names;

  LabSigning(SettingsReader settings, Signatories signatories, UserNames names) {
    this.settings = settings;
    this.signatories = signatories;
    this.names = names;
  }

  Policy policy() {
    return new Policy(
        on("lab.signatoryOnly"),
        on("lab.secondPersonVerification"),
        on("lab.criticalCallRequired"));
  }

  int escalateMins() {
    return number("lab.criticalEscalateMins", DEFAULT_ESCALATE_MINS);
  }

  boolean payBeforeHandover() {
    return on("lab.payBeforeHandover");
  }

  int number(String key, int otherwise) {
    return settings.amount(key).map(BigDecimal::intValue).filter(n -> n > 0).orElse(otherwise);
  }

  String text(String key) {
    return settings.text(key).orElse(null);
  }

  String establishmentRegNo() {
    return settings.text("hospital.establishmentRegNo").orElse(null);
  }

  /** The signature frozen on a report: the signatory's details, or only the name without them. */
  Signature signature(long userId) {
    return signatory(userId)
        .map(
            s ->
                new Signature(
                    userId, s.name(), s.qualification(), s.councilRegNo(), s.signatureFileId()))
        .orElseGet(
            () -> new Signature(userId, names.of(List.of(userId)).get(userId), null, null, null));
  }

  Optional<Signatory> signatory(long userId) {
    return signatories.of(userId);
  }

  /** Everyone who may release a result, by user id. */
  Map<Long, String> verifiers() {
    if (!policy().signatoryOnly()) {
      return names.holding(VERIFY);
    }
    Map<Long, String> m = new java.util.LinkedHashMap<>();
    signatories.holding(VERIFY).forEach(s -> m.put(s.userId(), s.name()));
    return m;
  }

  Map<Long, String> names(Collection<Long> userIds) {
    return names.of(userIds);
  }

  private boolean on(String key) {
    return settings.text(key).map(v -> !"false".equalsIgnoreCase(v)).orElse(true);
  }
}
