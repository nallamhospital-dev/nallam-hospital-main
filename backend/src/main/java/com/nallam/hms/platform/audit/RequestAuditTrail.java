package com.nallam.hms.platform.audit;

import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.auth.AuthenticatedUser;
import com.nallam.hms.platform.network.ClientIpResolver;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** {@link AuditTrail} for module code running inside a signed-in web request. */
@Component
class RequestAuditTrail implements AuditTrail {

  private static final Pattern ACTION = Pattern.compile("[A-Z][A-Z0-9_]{2,39}");

  private final AuditService audit;
  private final ClientIpResolver clientIp;

  RequestAuditTrail(AuditService audit, ClientIpResolver clientIp) {
    this.audit = audit;
    this.clientIp = clientIp;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(String action, String entity, String entityId, Map<String, ?> details) {
    if (!ACTION.matcher(action).matches()) {
      throw new IllegalArgumentException("Audit actions are upper-case codes");
    }
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !(auth.getPrincipal() instanceof AuthenticatedUser me)) {
      throw new IllegalStateException("Module actions are audited only for a signed-in user");
    }
    String ip =
        RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes request
            ? clientIp.resolve(request.getRequest()).getHostAddress()
            : me.ip();
    audit.write(action, entity, entityId, me.userId(), details, ip, me.workstationId());
  }
}
