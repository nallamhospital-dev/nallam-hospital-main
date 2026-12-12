package com.nallam.hms.platform.auth;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Step 1 of sign-in (01-platform §4.1): 5 tries a minute per user name from one address (07) and 30
 * a minute per address overall, so a whole ward behind one address is not blocked by one person.
 * Kept in memory; the app runs as one instance (D-005).
 */
@Component
public class SignInRateLimiter {

  private static final int MAX_KEYS = 10_000;

  private final Map<String, Bucket> buckets =
      new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
          return size() > MAX_KEYS;
        }
      };

  /** True when this attempt may go ahead; false means answer 429 without checking anything. */
  public synchronized boolean tryAttempt(String ip, String accountKey) {
    Bucket perAddress = buckets.computeIfAbsent("ip:" + ip, k -> bucket(30));
    Bucket perAccount = buckets.computeIfAbsent("acct:" + ip + "|" + accountKey, k -> bucket(5));
    if (perAccount.getAvailableTokens() < 1) {
      return false;
    }
    if (!perAddress.tryConsume(1)) {
      return false;
    }
    return perAccount.tryConsume(1);
  }

  synchronized void clear() {
    buckets.clear();
  }

  private static Bucket bucket(int perMinute) {
    return Bucket.builder()
        .addLimit(
            Bandwidth.builder()
                .capacity(perMinute)
                .refillIntervally(perMinute, Duration.ofMinutes(1))
                .build())
        .build();
  }
}
