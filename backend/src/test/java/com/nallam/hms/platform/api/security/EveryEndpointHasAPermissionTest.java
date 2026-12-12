package com.nallam.hms.platform.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * P-16 (rule 5): every endpoint carries its own {@code @PreAuthorize}, so a new endpoint without a
 * permission fails the build instead of falling back to "any signed-in user".
 */
class EveryEndpointHasAPermissionTest {

  /** The only endpoints anyone may call: before sign-in there is no one to check. */
  private static final Set<String> PUBLIC =
      Set.of(
          "AuthController.csrf",
          "AuthController.login",
          "AuthController.twoStep",
          "AuthController.logout",
          // The hospital name and sign-in banner text, shown on the sign-in page itself.
          "SettingsController.branding");

  @Test
  void everyEndpointChecksAPermission() throws Exception {
    List<String> missing = new ArrayList<>();
    List<String> publicByMistake = new ArrayList<>();
    List<String> seen = new ArrayList<>();
    for (Class<?> controller : controllers()) {
      for (Method method : controller.getDeclaredMethods()) {
        if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
          continue;
        }
        String name = controller.getSimpleName() + "." + method.getName();
        seen.add(name);
        PreAuthorize rule = method.getAnnotation(PreAuthorize.class);
        if (rule == null) {
          missing.add(name);
        } else if (rule.value().contains("permitAll") && !PUBLIC.contains(name)) {
          publicByMistake.add(name);
        }
      }
    }
    assertThat(seen).as("controllers found").hasSizeGreaterThan(20).containsAll(PUBLIC);
    assertThat(missing).as("endpoints without @PreAuthorize").isEmpty();
    assertThat(publicByMistake).as("endpoints open to everyone").isEmpty();
  }

  private static List<Class<?>> controllers() throws ClassNotFoundException {
    var scanner = new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
    List<Class<?>> found = new ArrayList<>();
    for (var bean : scanner.findCandidateComponents("com.nallam.hms")) {
      Class<?> type = Class.forName(bean.getBeanClassName());
      // Test-only probe controllers live under target/test-classes.
      String source = type.getProtectionDomain().getCodeSource().getLocation().getPath();
      if (!source.contains("test-classes")) {
        found.add(type);
      }
    }
    return found.stream()
        .filter(c -> Arrays.stream(c.getDeclaredMethods()).findAny().isPresent())
        .toList();
  }
}
