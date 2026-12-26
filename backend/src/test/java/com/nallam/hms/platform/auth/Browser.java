package com.nallam.hms.platform.auth;

import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.json.JsonMapper;

/**
 * Behaves like the real app in a browser: keeps cookies, echoes the CSRF cookie in X-XSRF-TOKEN,
 * and always calls from the same address. Each browser gets its own 127.x address so rate limits of
 * one test never touch another.
 */
public final class Browser {

  private static final AtomicInteger NEXT_ADDRESS = new AtomicInteger(1);
  private static final JsonMapper JSON = new JsonMapper();

  private final MockMvc mvc;
  private final Map<String, String> cookies = new LinkedHashMap<>();
  private final String ip;
  private boolean sendCsrf = true;

  public Browser(MockMvc mvc) {
    this(mvc, nextLoopbackAddress());
  }

  public Browser(MockMvc mvc, String ip) {
    this.mvc = mvc;
    this.ip = ip;
  }

  public static String nextLoopbackAddress() {
    int n = NEXT_ADDRESS.getAndIncrement();
    return "127.0." + (n / 250) + "." + (n % 250 + 1);
  }

  public Browser withoutCsrfHeader() {
    sendCsrf = false;
    return this;
  }

  public String cookie(String name) {
    return cookies.get(name);
  }

  public void forgetCookie(String name) {
    cookies.remove(name);
  }

  public void setCookie(String name, String value) {
    cookies.put(name, value);
  }

  public ResultActions get(String path) throws Exception {
    return perform(MockMvcRequestBuilders.get(path));
  }

  public ResultActions post(String path, Map<String, ?> body) throws Exception {
    MockHttpServletRequestBuilder request = MockMvcRequestBuilders.post(path);
    if (body != null) {
      request.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
    }
    return perform(request);
  }

  public ResultActions put(String path, Map<String, ?> body) throws Exception {
    return perform(
        MockMvcRequestBuilders.put(path)
            .contentType(MediaType.APPLICATION_JSON)
            .content(JSON.writeValueAsString(body)));
  }

  public ResultActions patch(String path, Map<String, ?> body) throws Exception {
    return perform(
        MockMvcRequestBuilders.patch(path)
            .contentType(MediaType.APPLICATION_JSON)
            .content(JSON.writeValueAsString(body)));
  }

  /** A posting as the app sends it: the same key means the same press of the button. */
  public ResultActions postOnce(String path, String key, Map<String, ?> body) throws Exception {
    return perform(
        MockMvcRequestBuilders.post(path)
            .header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON)
            .content(JSON.writeValueAsString(body)));
  }

  /** The live line as a browser's EventSource opens it: it accepts only an event stream. */
  public ResultActions getLiveLine(String path) throws Exception {
    return perform(MockMvcRequestBuilders.get(path).header("Accept", "text/event-stream"));
  }

  /** A call the screen makes by itself (the bell), which must not count as activity. */
  public ResultActions getInBackground(String path) throws Exception {
    return perform(MockMvcRequestBuilders.get(path).header("X-HMS-Background", "1"));
  }

  public ResultActions upload(String path, String fileName, byte[] bytes) throws Exception {
    return perform(
        MockMvcRequestBuilders.multipart(path)
            .file(
                new org.springframework.mock.web.MockMultipartFile("file", fileName, null, bytes)));
  }

  public ResultActions delete(String path) throws Exception {
    return perform(MockMvcRequestBuilders.delete(path));
  }

  public ResultActions post(String path) throws Exception {
    return post(path, null);
  }

  /** What the sign-in page does on load: fetch the CSRF cookie. */
  public Browser openSignInPage() throws Exception {
    get("/api/v1/auth/csrf");
    return this;
  }

  private ResultActions perform(
      org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder<?> request)
      throws Exception {
    request.with(
        r -> {
          r.setRemoteAddr(ip);
          return r;
        });
    if (!cookies.isEmpty()) {
      request.cookie(
          cookies.entrySet().stream()
              .map(e -> new Cookie(e.getKey(), e.getValue()))
              .toArray(Cookie[]::new));
    }
    String token = cookies.get("XSRF-TOKEN");
    if (sendCsrf && token != null) {
      request.header("X-XSRF-TOKEN", token);
    }
    ResultActions result = mvc.perform(request);
    absorbCookies(result.andReturn().getResponse());
    return result;
  }

  private void absorbCookies(MockHttpServletResponse response) {
    for (String header : response.getHeaders(HttpHeaders.SET_COOKIE)) {
      String pair = header.split(";", 2)[0];
      int eq = pair.indexOf('=');
      String name = pair.substring(0, eq).trim();
      String value = pair.substring(eq + 1).trim();
      boolean deleted =
          value.isEmpty() || header.toLowerCase(java.util.Locale.ROOT).contains("max-age=0");
      if (deleted) {
        cookies.remove(name);
      } else {
        cookies.put(name, value);
      }
    }
  }
}
