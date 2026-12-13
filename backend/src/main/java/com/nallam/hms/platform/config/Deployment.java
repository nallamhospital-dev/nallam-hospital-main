package com.nallam.hms.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Which environment this server is (D-039). There are two: STAGING (developer laptops and the test
 * server and laptops, profiles {@code stage} and {@code dev}) and PRODUCTION. A missing value means
 * production, so a forgotten setting can only ever make the app stricter.
 */
@ConfigurationProperties("hms.deployment")
public record Deployment(@DefaultValue("PRODUCTION") Environment environment) {

  public enum Environment {
    STAGING,
    PRODUCTION
  }

  public boolean isStaging() {
    return environment == Environment.STAGING;
  }
}
