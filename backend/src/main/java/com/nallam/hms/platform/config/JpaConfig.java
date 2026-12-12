package com.nallam.hms.platform.config;

import java.time.Clock;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Fills created/updated by and at from the signed-in user and the injected clock. */
@Configuration(proxyBeanMethods = false)
@EnableJpaAuditing(auditorAwareRef = "currentUserId", dateTimeProviderRef = "auditingTime")
class JpaConfig {

  @Bean
  AuditorAware<Long> currentUserId() {
    return () -> {
      Authentication auth = SecurityContextHolder.getContext().getAuthentication();
      return auth != null && auth.getPrincipal() instanceof UserIdentity user
          ? Optional.of(user.userId())
          : Optional.empty();
    };
  }

  @Bean
  DateTimeProvider auditingTime(Clock clock) {
    return () -> Optional.of(DbTime.millis(clock.instant()));
  }
}
