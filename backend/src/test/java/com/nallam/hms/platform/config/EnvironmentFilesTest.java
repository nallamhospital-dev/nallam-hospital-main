package com.nallam.hms.platform.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The one variable SPRING_PROFILES_ACTIVE picks the right file (D-049). Only the configuration
 * files are loaded here: no database, no beans of the application.
 */
class EnvironmentFilesTest {

  @Configuration(proxyBeanMethods = false)
  static class Nothing {}

  private static Environment load(String profile) {
    SpringApplication app = new SpringApplication(Nothing.class);
    app.setWebApplicationType(WebApplicationType.NONE);
    app.setAdditionalProfiles(profile);
    app.setLogStartupInfo(false);
    try (ConfigurableApplicationContext ctx = app.run()) {
      return ctx.getEnvironment();
    }
  }

  @ParameterizedTest(name = "{0} → environment {1}, cookie {2}, seed {3}")
  @CsvSource({
    "dev, STAGING, HMS_SESSION, true",
    "stage, STAGING, __Host-HMS_SESSION, true",
    "staging, STAGING, __Host-HMS_SESSION, true",
    "prod, PRODUCTION, __Host-HMS_SESSION, false"
  })
  void eachProfileLoadsItsOwnFile(String profile, String environment, String cookie, boolean seed) {
    Environment env = load(profile);
    assertThat(env.getProperty("hms.deployment.environment")).isEqualTo(environment);
    assertThat(env.getProperty("server.servlet.session.cookie.name")).isEqualTo(cookie);
    assertThat(env.getProperty("spring.flyway.locations")).contains("db/migration");
    assertThat(env.getProperty("spring.flyway.locations").contains("db/dev-seed")).isEqualTo(seed);
  }

  @ParameterizedTest(name = "{0} keeps production-strength sign-in: {1}")
  @CsvSource({"dev, false", "stage, false", "prod, true"})
  void onlyProdKeepsStrictSignIn(String profile, boolean strict) {
    Environment env = load(profile);
    assertThat(env.getProperty("hms.sign-in.password-min-length") == null).isEqualTo(strict);
    assertThat(env.getProperty("springdoc.swagger-ui.enabled", Boolean.class))
        .isEqualTo("dev".equals(profile));
  }
}
