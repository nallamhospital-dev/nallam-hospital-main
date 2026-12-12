package com.nallam.hms;

import java.time.Instant;
import java.time.ZoneId;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.mysql.MySQLContainer;

/** A real MySQL 8.4 for integration tests (docs/ai/13: no H2, no database mocks). */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

  /**
   * Skipped when HMS_IT_DB=external: the tests then use SPRING_DATASOURCE_* (e.g. a TiDB test
   * database, D-031) to prove the schema and queries work there too.
   */
  @Bean
  @ServiceConnection
  @ConditionalOnExpression("'${HMS_IT_DB:container}' != 'external'")
  MySQLContainer mysql() {
    return new MySQLContainer("mysql:8.4").withDatabaseName("nallam_hms");
  }

  /** Starts at real time so session rows written by the store and the app's own times agree. */
  @Bean
  @Primary
  MutableClock testClock() {
    return new MutableClock(Instant.now(), ZoneId.of("Asia/Kolkata"));
  }
}
