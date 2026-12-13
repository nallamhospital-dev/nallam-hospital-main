package com.nallam.hms.platform.api.numbers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.TestcontainersConfiguration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/** Phase 1 "done when" 10: no duplicate numbers under parallel load (01-platform §12). */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class NumberServiceIT {

  /** A year no other test uses, so counts start from nothing. */
  private static final LocalDate DAY = LocalDate.of(2031, 3, 15);

  @Autowired NumberService numbers;
  @Autowired TransactionTemplate tx;
  @Autowired JdbcClient jdbc;

  private String inSave(NumberKey key, LocalDate day) {
    String value = tx.execute(s -> numbers.next(key, day));
    return value;
  }

  private String inSave(NumberKey key, LocalDate day, String scope) {
    String value = tx.execute(s -> numbers.next(key, day, scope));
    return value;
  }

  @BeforeEach
  void clean() {
    jdbc.sql(
            "DELETE FROM number_sequences WHERE period LIKE '2031%' OR period LIKE '2032%'"
                + " OR seq_key IN ('PHARMACY_BILL', 'LAB_BILL', 'IP_BILL')")
        .update();
  }

  @Test
  void parallelCountersNeverShareANumber() throws Exception {
    int counters = 12;
    int billsEach = 25;
    CountDownLatch start = new CountDownLatch(1);
    List<Callable<List<String>>> work = new ArrayList<>();
    for (int c = 0; c < counters; c++) {
      work.add(
          () -> {
            start.await();
            List<String> mine = new ArrayList<>();
            for (int i = 0; i < billsEach; i++) {
              mine.add(inSave(NumberKey.PHARMACY_BILL, DAY));
            }
            return mine;
          });
    }
    ExecutorService pool = Executors.newFixedThreadPool(counters);
    try {
      List<Future<List<String>>> results = new ArrayList<>();
      for (Callable<List<String>> w : work) {
        results.add(pool.submit(w));
      }
      start.countDown();
      Set<String> all = new HashSet<>();
      int total = 0;
      for (Future<List<String>> f : results) {
        List<String> got = f.get();
        total += got.size();
        all.addAll(got);
      }
      assertThat(total).isEqualTo(counters * billsEach);
      assertThat(all).hasSize(total).contains("NH-PH-A000001", "NH-PH-A000300");
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void aCancelledSaveLeavesNoGap() {
    inSave(NumberKey.LAB_BILL, DAY);
    tx.executeWithoutResult(
        s -> {
          numbers.next(NumberKey.LAB_BILL, DAY);
          s.setRollbackOnly();
        });
    assertThat(inSave(NumberKey.LAB_BILL, DAY)).isEqualTo("NH-LB-A000002");
  }

  @Test
  void billSeriesRollToTheNextLetterAndNeverRestartByYear() {
    jdbc.sql(
            "INSERT INTO number_sequences (seq_key, period, current_value)"
                + " VALUES ('IP_BILL', '-', 999998)")
        .update();
    assertThat(inSave(NumberKey.IP_BILL, DAY)).isEqualTo("NH-IP-A999999");
    assertThat(inSave(NumberKey.IP_BILL, DAY)).isEqualTo("NH-IP-B000001");
    assertThat(inSave(NumberKey.IP_BILL, DAY.plusYears(1))).isEqualTo("NH-IP-B000002");
    assertThat(inSave(NumberKey.PHARMACY_BILL, DAY.plusYears(1))).isEqualTo("NH-PH-A000001");
  }

  @Test
  void yearlySeriesStartAgainAndDailyTokensArePerDepartment() {
    assertThat(inSave(NumberKey.GRN, DAY)).isEqualTo("GRN-2031-0001");
    assertThat(inSave(NumberKey.GRN, DAY.plusYears(1))).isEqualTo("GRN-2032-0001");
    assertThat(inSave(NumberKey.OP_TOKEN, DAY, "GM")).isEqualTo("GM-001");
    assertThat(inSave(NumberKey.OP_TOKEN, DAY, "GM")).isEqualTo("GM-002");
    assertThat(inSave(NumberKey.OP_TOKEN, DAY, "ORT")).isEqualTo("ORT-001");
    assertThat(inSave(NumberKey.OP_TOKEN, DAY.plusDays(1), "GM")).isEqualTo("GM-001");
  }

  @Test
  void aNumberIsOnlyGivenInsideTheSaveThatUsesIt() {
    assertThatThrownBy(() -> numbers.next(NumberKey.RECEIPT, DAY))
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThatThrownBy(() -> inSave(NumberKey.OP_TOKEN, DAY, "gm'; --"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
