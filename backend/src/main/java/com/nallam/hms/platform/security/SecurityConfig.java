package com.nallam.hms.platform.security;

import com.nallam.hms.platform.auth.AbsoluteSessionLimitFilter;
import com.nallam.hms.platform.auth.RoleChangeFilter;
import com.nallam.hms.platform.auth.SessionEndings;
import com.nallam.hms.platform.auth.SignInError;
import com.nallam.hms.platform.auth.SignInException;
import com.nallam.hms.platform.auth.SignInPolicy;
import com.nallam.hms.platform.auth.SignInService;
import com.nallam.hms.platform.config.HmsProperties;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Secure by default (docs/ai/07, D-022): every request needs a fully signed-in user unless it is
 * listed here, errors use the standard body, and the browser gets strict security headers. A
 * session that must still change its password or set up two-step sign-in reaches only /auth and
 * /me.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
class SecurityConfig {

  // The API serves JSON only; it never needs to load anything or be framed.
  private static final String API_CSP = "default-src 'none'; frame-ancestors 'none'";

  // Swagger UI (dev only) needs its own scripts, styles and images.
  private static final String API_DOCS_CSP =
      "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline';"
          + " frame-ancestors 'none'; object-src 'none'; base-uri 'self'";

  private static final String PERMISSIONS_POLICY =
      "camera=(), microphone=(), geolocation=(), payment=(), usb=(), interest-cohort=()";

  @Bean
  CsrfTokenRepository csrfTokenRepository(
      @Value("${server.servlet.session.cookie.secure:true}") boolean secureCookies) {
    // Readable by the page on purpose: the SPA echoes it in X-XSRF-TOKEN (cookie-to-header).
    CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
    repository.setCookieCustomizer(cookie -> cookie.secure(secureCookies).sameSite("Strict"));
    return repository;
  }

  @Bean
  SecurityFilterChain apiSecurity(
      HttpSecurity http,
      HmsProperties properties,
      SignInPolicy policy,
      Clock clock,
      CsrfTokenRepository csrfTokens,
      ObjectProvider<JdbcClient> jdbc,
      ObjectProvider<SessionEndings> endings,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors)
      throws Exception {
    boolean apiDocsPublic = properties.security().apiDocsPublic();

    http.authorizeHttpRequests(
            auth -> {
              auth.requestMatchers("/actuator/health", "/actuator/health/**").permitAll();
              auth.requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf", "/api/v1/settings/branding")
                  .permitAll();
              auth.requestMatchers(
                      HttpMethod.POST,
                      "/api/v1/auth/login",
                      "/api/v1/auth/two-step",
                      "/api/v1/auth/logout")
                  .permitAll();
              auth.requestMatchers("/api/v1/auth/**", "/api/v1/me/**").authenticated();
              if (apiDocsPublic) {
                auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                    .permitAll();
              }
              auth.anyRequest().hasAuthority(SignInService.FULL_SESSION_AUTHORITY);
            })
        .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokens))
        .addFilterAfter(
            new AbsoluteSessionLimitFilter(clock, policy, errors),
            SecurityContextHolderFilter.class)
        .addFilterAfter(
            // The web-layer test slice has no database; the running application always has one.
            new RoleChangeFilter(jdbc.getIfAvailable(), endings.getIfAvailable()),
            AbsoluteSessionLimitFilter.class)
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(AbstractHttpConfigurer::disable)
        .exceptionHandling(
            ex ->
                ex.authenticationEntryPoint(
                        (request, response, failure) ->
                            errors.resolveException(
                                request,
                                response,
                                null,
                                // A cookie that no longer matches a session: ended for a known
                                // reason (signed in elsewhere, an administrator), else idle.
                                request.getRequestedSessionId() != null
                                        && !request.isRequestedSessionIdValid()
                                    ? new SignInException(
                                        endedReason(endings, request.getRequestedSessionId()))
                                    : failure))
                    .accessDeniedHandler(
                        (request, response, denied) ->
                            errors.resolveException(request, response, null, denied)))
        .headers(
            headers ->
                headers
                    .contentSecurityPolicy(
                        csp -> csp.policyDirectives(apiDocsPublic ? API_DOCS_CSP : API_CSP))
                    .frameOptions(frame -> frame.deny())
                    .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                    .httpStrictTransportSecurity(
                        hsts ->
                            hsts.includeSubDomains(true).preload(true).maxAgeInSeconds(31536000))
                    .addHeaderWriter(
                        new StaticHeadersWriter("Permissions-Policy", PERMISSIONS_POLICY))
                    .addHeaderWriter(
                        new StaticHeadersWriter("Cross-Origin-Opener-Policy", "same-origin"))
                    .addHeaderWriter(
                        new StaticHeadersWriter("Cross-Origin-Resource-Policy", "same-origin")));
    return http.build();
  }

  private static SignInError endedReason(ObjectProvider<SessionEndings> endings, String sessionId) {
    SessionEndings store = endings.getIfAvailable();
    return store == null
        ? SignInError.SESSION_EXPIRED
        : store.reasonFor(sessionId).orElse(SignInError.SESSION_EXPIRED);
  }
}
