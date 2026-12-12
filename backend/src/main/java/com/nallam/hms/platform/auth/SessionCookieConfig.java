package com.nallam.hms.platform.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.jdbc.MySqlJdbcIndexedSessionRepositoryCustomizer;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

/**
 * The session cookie, set explicitly: Spring Session does not take server.servlet.session.cookie on
 * its own, and would otherwise send a script-readable "SESSION" cookie. HttpOnly, SameSite Strict,
 * Secure outside dev, whole-site path (docs/ai/07, D-022). SessionCookieIT guards this.
 */
@Configuration(proxyBeanMethods = false)
class SessionCookieConfig {

  @Bean
  CookieSerializer sessionCookie(
      @Value("${server.servlet.session.cookie.name:HMS_SESSION}") String name,
      @Value("${server.servlet.session.cookie.secure:true}") boolean secure) {
    DefaultCookieSerializer cookie = new DefaultCookieSerializer();
    cookie.setCookieName(name);
    cookie.setUseHttpOnlyCookie(true);
    cookie.setUseSecureCookie(secure);
    cookie.setSameSite("Strict");
    cookie.setCookiePath("/");
    // The browser keeps it only until it closes; the server decides when it ends.
    cookie.setCookieMaxAge(-1);
    return cookie;
  }

  /**
   * Screens fire several requests at once on one session; each may add the same new attribute, and
   * the stock INSERT then fails on the primary key (seen as 500s in the 2026-12-12 walk-through).
   * Spring Session's MySQL customizer turns that insert into an upsert; TiDB speaks the same SQL.
   */
  @Bean
  MySqlJdbcIndexedSessionRepositoryCustomizer sessionAttributeUpsert() {
    return new MySqlJdbcIndexedSessionRepositoryCustomizer();
  }
}
