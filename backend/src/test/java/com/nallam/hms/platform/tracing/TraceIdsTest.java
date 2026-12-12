package com.nallam.hms.platform.tracing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;

class TraceIdsTest {

  @Test
  void newId_isSixteenHexCharacters() {
    assertThat(TraceIds.newId()).matches("[0-9a-f]{16}");
  }

  @Test
  void acceptOrCreate_keepsPlainIncomingId() {
    assertThat(TraceIds.acceptOrCreate("nginx-8f2c1a9e7b3d")).isEqualTo("nginx-8f2c1a9e7b3d");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"short", "has space in it", "line\nbreak-injection", "x;drop table"})
  void acceptOrCreate_replacesMissingOrUnsafeId(String incoming) {
    assertThat(TraceIds.acceptOrCreate(incoming)).matches("[0-9a-f]{16}");
  }

  @Test
  void current_readsTheRequestTraceIdOrSaysNone() {
    MDC.clear();
    assertThat(TraceIds.current()).isEqualTo("none");
    MDC.put(TraceIds.MDC_KEY, "abc123def4567890");
    try {
      assertThat(TraceIds.current()).isEqualTo("abc123def4567890");
    } finally {
      MDC.clear();
    }
  }
}
