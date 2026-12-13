package com.nallam.hms.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.store.domain.GrnRules;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Receive-stock checks and owner exceptions (K09 §3, source §7.3–7.4). */
class GrnRulesTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 13);
  private static final GrnRules.Limits LIMITS =
      new GrnRules.Limits(30, BigDecimal.TEN, new BigDecimal("250000"));

  private static GrnRules.Line line(
      String type, String batch, String mfg, String exp, String inv, String rec, String rate) {
    return new GrnRules.Line(
        1,
        type,
        batch,
        mfg == null ? null : LocalDate.parse(mfg),
        exp == null ? null : LocalDate.parse(exp),
        new BigDecimal(inv),
        new BigDecimal(rec),
        rate == null ? null : new BigDecimal(rate),
        null);
  }

  @Test
  void aGoodMedicineLinePasses() {
    GrnRules.check(line("MEDICINE", "B1", "2026-01-01", "2028-01-01", "100", "100", "2.10"), TODAY);
    GrnRules.check(line("GENERAL", null, null, null, "5", "5", "40"), TODAY);
  }

  @ParameterizedTest(name = "{0} batch={1} mfg={2} exp={3} qty={4}/{5} rate={6} is refused")
  @CsvSource({
    "MEDICINE, , , 2028-01-01, 10, 10, 1",
    "MEDICINE, B1, , , 10, 10, 1",
    "CONSUMABLE, , , , 10, 10, 1",
    "MEDICINE, B1, 2026-12-14, 2028-01-01, 10, 10, 1",
    "MEDICINE, B1, 2028-02-01, 2028-01-01, 10, 10, 1",
    "MEDICINE, B1, , 2028-01-01, 10, 10.5, 1",
    "MEDICINE, B1, , 2028-01-01, 0, 10, 1",
    "MEDICINE, B1, , 2028-01-01, 10, 10, ",
    "MEDICINE, B1, , 2028-01-01, 10, 10, 1.005"
  })
  void badLinesStopTheBill(
      String type, String batch, String mfg, String exp, String inv, String rec, String rate) {
    assertThatThrownBy(() -> GrnRules.check(line(type, batch, mfg, exp, inv, rec, rate), TODAY))
        .isInstanceOf(BusinessRuleException.class);
  }

  @Test
  void theOwnerSeesExpiredShortDatedDifferentAndHighValueBills() {
    List<String> out =
        GrnRules.exceptions(
            false,
            List.of(
                line("MEDICINE", "A", null, "2026-12-01", "10", "10", "1"),
                line("MEDICINE", "B", null, "2027-01-05", "10", "10", "1"),
                line("MEDICINE", "C", null, "2028-01-01", "100", "88", "1")),
            new BigDecimal("300000"),
            TODAY,
            LIMITS);
    assertThat(out)
        .containsExactly(
            "Supplier is inactive",
            "Line 1: batch already expired",
            "Line 1: short-dated (expires within 30 days)",
            "Line 1: received differs from invoice by 12%",
            "Bill above Rs 250000");
  }

  @Test
  void anOrdinaryBillNeedsNoApproval() {
    assertThat(
            GrnRules.exceptions(
                true,
                List.of(line("MEDICINE", "A", null, "2028-01-01", "100", "95", "1")),
                new BigDecimal("1000"),
                TODAY,
                LIMITS))
        .isEmpty();
  }

  @Test
  void generalItemsTakeTheReceiptNumberAsBatch() {
    assertThat(GrnRules.batchNo(null, "GENERAL", "GRN-2026-0001")).isEqualTo("GRN-2026-0001");
    assertThat(GrnRules.batchNo(" ab12 ", "MEDICINE", "GRN-2026-0001")).isEqualTo("AB12");
  }
}
