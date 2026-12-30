package com.nallam.hms.common.lab.application;

import com.nallam.hms.common.lab.domain.LabVerifyRules.Policy;
import com.nallam.hms.platform.api.security.Signatories;
import com.nallam.hms.platform.api.security.Signatories.Signatory;
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.platform.api.settings.SettingsReader;
import java.math.BigDecimal;
import java.util.Collection;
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
    return settings
        .amount("lab.criticalEscalateMins")
        .map(BigDecimal::intValue)
        .filter(m -> m > 0)
        .orElse(DEFAULT_ESCALATE_MINS);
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
