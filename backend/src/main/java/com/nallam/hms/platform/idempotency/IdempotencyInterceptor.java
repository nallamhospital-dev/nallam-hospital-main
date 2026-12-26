package com.nallam.hms.platform.idempotency;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.CommonError;
import com.nallam.hms.platform.api.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the first answer under (user, endpoint, key). The unique row is written before the work, in
 * the same transaction: a second request at the same moment waits on it, then reads the answer. If
 * the work fails, the row goes with it and the key may be used again.
 */
class IdempotencyInterceptor implements MethodInterceptor {

  static final String HEADER = "Idempotency-Key";

  private static final Logger log = LoggerFactory.getLogger(IdempotencyInterceptor.class);
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Pattern KEY = Pattern.compile("[A-Za-z0-9-]{8,64}");
  private static final int KEEP_HOURS = 24;
  private static final int PURGE_BATCH = 500;

  private final ObjectProvider<JdbcClient> jdbc;
  private final ObjectProvider<PlatformTransactionManager> transactions;
  private final ObjectProvider<CurrentUser> currentUser;
  private final ObjectProvider<Clock> clock;
  private final AtomicReference<LocalDateTime> lastPurge = new AtomicReference<>(LocalDateTime.MIN);

  IdempotencyInterceptor(
      ObjectProvider<JdbcClient> jdbc,
      ObjectProvider<PlatformTransactionManager> transactions,
      ObjectProvider<CurrentUser> currentUser,
      ObjectProvider<Clock> clock) {
    this.jdbc = jdbc;
    this.transactions = transactions;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Override
  public Object invoke(MethodInvocation call) throws Throwable {
    HttpServletRequest request = request();
    String key = request == null ? null : request.getHeader(HEADER);
    if (key == null) {
      return call.proceed();
    }
    if (!KEY.matcher(key).matches()) {
      throw new BusinessRuleException(CommonError.BAD_REQUEST);
    }
    long user = currentUser.getObject().id();
    String endpoint = request.getMethod() + " " + request.getRequestURI();
    try {
      Object answer =
          new TransactionTemplate(transactions.getObject())
              .execute(status -> first(call, user, endpoint, key));
      purge();
      return answer;
    } catch (AlreadyAnswered repeated) {
      log.info("Repeated request answered from the first one endpoint={}", endpoint);
      return kept(call, user, endpoint, key);
    } catch (Checked wrapped) {
      throw wrapped.getCause();
    }
  }

  private Object first(MethodInvocation call, long user, String endpoint, String key) {
    try {
      jdbc.getObject()
          .sql(
              "INSERT INTO idempotent_requests (user_id, endpoint, request_key, created_at)"
                  + " VALUES (:user, :endpoint, :key, :at)")
          .param("user", user)
          .param("endpoint", endpoint)
          .param("key", key)
          .param("at", LocalDateTime.now(clock.getObject()))
          .update();
    } catch (DuplicateKeyException e) {
      throw new AlreadyAnswered();
    }
    Object answer = proceed(call);
    jdbc.getObject()
        .sql(
            "UPDATE idempotent_requests SET response = :response"
                + " WHERE user_id = :user AND endpoint = :endpoint AND request_key = :key")
        .param("response", JSON.writeValueAsString(answer))
        .param("user", user)
        .param("endpoint", endpoint)
        .param("key", key)
        .update();
    return answer;
  }

  private static Object proceed(MethodInvocation call) {
    try {
      return call.proceed();
    } catch (RuntimeException | Error e) {
      throw e;
    } catch (Throwable e) {
      throw new Checked(e);
    }
  }

  private Object kept(MethodInvocation call, long user, String endpoint, String key) {
    String response =
        jdbc.getObject()
            .sql(
                "SELECT response FROM idempotent_requests"
                    + " WHERE user_id = :user AND endpoint = :endpoint AND request_key = :key")
            .param("user", user)
            .param("endpoint", endpoint)
            .param("key", key)
            .query(String.class)
            .single();
    return JSON.readValue(response, JSON.constructType(call.getMethod().getGenericReturnType()));
  }

  /**
   * Answers may hold patient names, so none stays longer than a day. Rows go by id: a range delete
   * would lock the gap where new rows are being written.
   */
  private void purge() {
    LocalDateTime now = LocalDateTime.now(clock.getObject());
    LocalDateTime last = lastPurge.get();
    if (last.isAfter(now.minusHours(1)) || !lastPurge.compareAndSet(last, now)) {
      return;
    }
    try {
      List<Long> old =
          jdbc.getObject()
              .sql("SELECT id FROM idempotent_requests WHERE created_at < :t LIMIT " + PURGE_BATCH)
              .param("t", now.minusHours(KEEP_HOURS))
              .query(Long.class)
              .list();
      if (!old.isEmpty()) {
        jdbc.getObject()
            .sql("DELETE FROM idempotent_requests WHERE id IN (:ids)")
            .param("ids", old)
            .update();
      }
    } catch (DataAccessException e) {
      log.warn("Old idempotent requests were not removed; the next hour tries again", e);
    }
  }

  private static HttpServletRequest request() {
    return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a
        ? a.getRequest()
        : null;
  }

  private static final class AlreadyAnswered extends RuntimeException {
    private static final long serialVersionUID = 1L;
  }

  private static final class Checked extends RuntimeException {
    private static final long serialVersionUID = 1L;

    Checked(Throwable cause) {
      super(cause);
    }
  }
}
