package com.nallam.hms.platform.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** D-006: one injected IST clock, so tests can fix time and nobody calls {@code now()} directly. */
@Configuration(proxyBeanMethods = false)
class TimeConfig {

  @Bean
  Clock clock(HmsProperties properties) {
    return Clock.system(properties.timezone());
  }
}
