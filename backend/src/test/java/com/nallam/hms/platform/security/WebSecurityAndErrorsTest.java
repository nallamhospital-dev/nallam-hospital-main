package com.nallam.hms.platform.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nallam.hms.platform.auth.SignInPolicy;
import com.nallam.hms.platform.config.HmsProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The web and security layer without a database: one error body for every failure, CSRF on writes,
 * 401 before sign-in, 403 without the permission, strict headers, trace ids.
 */
@WebMvcTest(controllers = ErrorProbeController.class)
@Import({SecurityConfig.class, WebSecurityAndErrorsTest.FixedClock.class})
@EnableConfigurationProperties({HmsProperties.class, SignInPolicy.class})
@ActiveProfiles("test")
class WebSecurityAndErrorsTest {

  private static final String TRACE_ID = "[0-9a-f]{16}";
  // A fully signed-in session (SignInService.FULL_SESSION_AUTHORITY).
  private static final String FULL = "STAGE_FULL";

  @TestConfiguration(proxyBeanMethods = false)
  static class FixedClock {
    @Bean
    Clock clock() {
      return Clock.fixed(Instant.parse("2026-12-06T04:45:00Z"), ZoneId.of("Asia/Kolkata"));
    }
  }

  @Autowired MockMvc mvc;

  @Test
  void notSignedIn_is401WithStandardBody() throws Exception {
    mvc.perform(get("/api/v1/test-probe/rule"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.status").value(401))
        .andExpect(jsonPath("$.code").value("NOT_SIGNED_IN"))
        .andExpect(jsonPath("$.message").value("Please sign in."))
        .andExpect(jsonPath("$.fieldErrors").isArray())
        .andExpect(jsonPath("$.traceId", matchesPattern(TRACE_ID)))
        .andExpect(jsonPath("$.timestamp").value("2026-12-06T10:15:00+05:30"))
        .andExpect(header().string("X-Trace-Id", matchesPattern(TRACE_ID)));
  }

  @Test
  void errorTraceId_matchesResponseHeader() throws Exception {
    mvc.perform(get("/api/v1/test-probe/rule").header("X-Request-Id", "nginx-0123456789"))
        .andExpect(header().string("X-Trace-Id", "nginx-0123456789"))
        .andExpect(jsonPath("$.traceId").value("nginx-0123456789"));
  }

  @Test
  void unsafeIncomingRequestId_isReplaced() throws Exception {
    mvc.perform(get("/api/v1/test-probe/rule").header("X-Request-Id", "evil\r\nSet-Cookie: x"))
        .andExpect(header().string("X-Trace-Id", matchesPattern(TRACE_ID)));
  }

  @Test
  void securityHeaders_areSetOnEveryResponse() throws Exception {
    mvc.perform(get("/api/v1/test-probe/rule").secure(true))
        .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")))
        .andExpect(header().string("X-Frame-Options", "DENY"))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(header().string("Referrer-Policy", "no-referrer"))
        .andExpect(header().string("Strict-Transport-Security", containsString("max-age=31536000")))
        .andExpect(header().string("Permissions-Policy", containsString("camera=()")))
        .andExpect(header().string("Cross-Origin-Opener-Policy", "same-origin"))
        .andExpect(header().string("Cross-Origin-Resource-Policy", "same-origin"));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void businessRule_is422WithCodeAndPlainMessage() throws Exception {
    mvc.perform(get("/api/v1/test-probe/rule"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("DISCOUNT_ABOVE_LIMIT"))
        .andExpect(jsonPath("$.message").value("Discount above 10% needs approval."));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void invalidBody_is400WithFieldErrors() throws Exception {
    mvc.perform(
            post("/api/v1/test-probe/validate")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"qty\":0}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.fieldErrors.length()").value(2));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void unreadableBody_is400() throws Exception {
    mvc.perform(
            post("/api/v1/test-probe/validate")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{not json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void postWithoutCsrfToken_is403SecurityCheckFailed() throws Exception {
    mvc.perform(
            post("/api/v1/test-probe/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"a\",\"qty\":1}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SECURITY_CHECK_FAILED"));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void postWithCsrfToken_isAccepted() throws Exception {
    mvc.perform(
            post("/api/v1/test-probe/validate")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"a\",\"qty\":1}"))
        .andExpect(status().isOk());
  }

  @Test
  @WithMockUser(authorities = {FULL, "patient.view"})
  void missingPermission_is403NotAllowed() throws Exception {
    mvc.perform(get("/api/v1/test-probe/owner-only"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("PERMISSION_DENIED"))
        .andExpect(jsonPath("$.message").value("Not allowed."));
  }

  @Test
  @WithMockUser(authorities = {FULL, "reports.view"})
  void withPermission_isAllowed() throws Exception {
    mvc.perform(get("/api/v1/test-probe/owner-only")).andExpect(status().isOk());
  }

  @Test
  @WithMockUser(authorities = FULL)
  void staleVersion_is409() throws Exception {
    mvc.perform(get("/api/v1/test-probe/stale"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STALE_VERSION"));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void unexpectedError_is500WithoutInternalDetails() throws Exception {
    mvc.perform(get("/api/v1/test-probe/boom"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(content().string(not(containsString("internal detail"))))
        .andExpect(content().string(not(containsString("IllegalStateException"))));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void unknownRoute_is404() throws Exception {
    mvc.perform(get("/api/v1/no-such-thing"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void wrongMethod_is405() throws Exception {
    mvc.perform(post("/api/v1/test-probe/rule").with(csrf()))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void unsupportedContentType_is415() throws Exception {
    mvc.perform(
            post("/api/v1/test-probe/validate")
                .with(csrf())
                .contentType(MediaType.TEXT_PLAIN)
                .content("x"))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void notFoundException_is404() throws Exception {
    mvc.perform(get("/api/v1/test-probe/missing"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void permissionDeniedException_is403() throws Exception {
    mvc.perform(get("/api/v1/test-probe/refused"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("PERMISSION_DENIED"));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void conflictException_is409() throws Exception {
    mvc.perform(get("/api/v1/test-probe/conflict"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STALE_VERSION"));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void invalidQueryParameter_is400WithFieldError() throws Exception {
    mvc.perform(get("/api/v1/test-probe/param").param("qty", "0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.fieldErrors.length()").value(1));
  }

  @Test
  @WithMockUser(authorities = FULL)
  void missingQueryParameter_is400() throws Exception {
    mvc.perform(get("/api/v1/test-probe/param"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @Test
  @WithMockUser(authorities = "reports.view")
  void sessionThatMustStillChangePassword_reachesNothingElse() throws Exception {
    mvc.perform(get("/api/v1/test-probe/owner-only"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("PERMISSION_DENIED"));
  }
}
