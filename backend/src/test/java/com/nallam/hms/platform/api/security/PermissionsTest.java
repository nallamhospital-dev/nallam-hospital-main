package com.nallam.hms.platform.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Java constants and the canonical JSON list never drift apart (K03 rules + roles.manage,
 * D-027).
 */
class PermissionsTest {

  @SuppressWarnings("unchecked")
  @Test
  void constantsMatchTheCanonicalList() throws Exception {
    Map<String, Object> json =
        new JsonMapper()
            .readValue(
                new ClassPathResource("security/permissions.json").getInputStream(), Map.class);
    Set<String> fromJson =
        ((List<Map<String, Object>>) json.get("permissions"))
            .stream().map(p -> (String) p.get("code")).collect(Collectors.toSet());
    Set<String> fromJava =
        Arrays.stream(Permissions.class.getDeclaredFields())
            .filter(f -> Modifier.isStatic(f.getModifiers()) && f.getType() == String.class)
            .map(PermissionsTest::value)
            .collect(Collectors.toSet());
    assertThat(fromJava).hasSize(115).isEqualTo(fromJson);
  }

  private static String value(Field field) {
    try {
      return (String) field.get(null);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }
}
