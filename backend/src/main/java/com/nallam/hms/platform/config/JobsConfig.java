package com.nallam.hms.platform.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Timed jobs (docs/ai/04 §jobs). Each job claims its rows with one conditional UPDATE, so a second
 * app instance never does the same work twice. Tests switch the timer off and call jobs directly.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "hms.jobs.enabled", havingValue = "true", matchIfMissing = true)
class JobsConfig {}
