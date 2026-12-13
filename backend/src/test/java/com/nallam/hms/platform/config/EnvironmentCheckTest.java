package com.nallam.hms.platform.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** One environment at a time (D-049). */
class EnvironmentCheckTest {

  @ParameterizedTest
  @ValueSource(strings = {"dev", "stage", "prod"})
  void oneEnvironmentStarts(String profile) {
    assertThatCode(() -> EnvironmentCheck.verify(List.of(profile))).doesNotThrowAnyException();
  }

  @Test
  void theOldStagingNameStillMeansStage() {
    assertThatCode(() -> EnvironmentCheck.verify(List.of("staging", "stage")))
        .doesNotThrowAnyException();
  }

  @Test
  void noneOrTwoAreRefusedWithWhatToSet() {
    assertThatThrownBy(() -> EnvironmentCheck.verify(List.of()))
        .hasMessageContaining("SPRING_PROFILES_ACTIVE");
    assertThatThrownBy(() -> EnvironmentCheck.verify(List.of("dev", "prod")))
        .hasMessageContaining("dev, prod");
  }

  @Test
  void testsUseTheirOwnProfile() {
    assertThatCode(() -> EnvironmentCheck.verify(List.of("test", "stage")))
        .doesNotThrowAnyException();
  }
}
