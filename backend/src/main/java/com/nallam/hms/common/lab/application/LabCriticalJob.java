package com.nallam.hms.common.lab.application;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Every minute: critical values nobody has phoned to the doctor in time (LR-28) and notifiable
 * cases past their deadline (LR-27).
 */
@Component
class LabCriticalJob {

  private static final Logger log = LoggerFactory.getLogger(LabCriticalJob.class);

  private final LabVerification verification;
  private final LabRegister register;

  LabCriticalJob(LabVerification verification, LabRegister register) {
    this.verification = verification;
    this.register = register;
  }

  @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
  void run() {
    MDC.put("traceId", UUID.randomUUID().toString().replace("-", "").substring(0, 16));
    try {
      long start = System.nanoTime();
      int told = verification.escalate() + register.tellOverdue();
      if (told > 0) {
        log.info(
            "Lab critical check done count={} ms={}",
            told,
            (System.nanoTime() - start) / 1_000_000);
      }
    } catch (RuntimeException e) {
      log.error("Lab critical check failed; it runs again in a minute", e);
    } finally {
      MDC.remove("traceId");
    }
  }
}
