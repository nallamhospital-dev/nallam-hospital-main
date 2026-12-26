package com.nallam.hms.platform.idempotency;

import com.nallam.hms.platform.api.idempotency.Idempotent;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.time.Clock;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
class IdempotencyConfig {

  // Providers, because an advisor is built before the beans it wraps and must not pull them early.
  @Bean
  @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
  static Advisor idempotencyAdvisor(
      ObjectProvider<JdbcClient> jdbc,
      ObjectProvider<PlatformTransactionManager> transactions,
      ObjectProvider<CurrentUser> currentUser,
      ObjectProvider<Clock> clock) {
    DefaultPointcutAdvisor advisor =
        new DefaultPointcutAdvisor(
            AnnotationMatchingPointcut.forMethodAnnotation(Idempotent.class),
            new IdempotencyInterceptor(jdbc, transactions, currentUser, clock));
    // Innermost: @PreAuthorize has already refused whoever may not call the endpoint.
    advisor.setOrder(Ordered.LOWEST_PRECEDENCE);
    return advisor;
  }
}
