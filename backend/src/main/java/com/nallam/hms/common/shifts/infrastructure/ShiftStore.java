package com.nallam.hms.common.shifts.infrastructure;

import com.nallam.hms.common.shifts.api.Counter;
import com.nallam.hms.common.shifts.domain.ShiftStatus;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for shifts and their cash counts; the only class that touches these tables. */
@Repository
public class ShiftStore {

  public record Stored(
      long id,
      String shiftNo,
      long userId,
      Counter counter,
      String slotName,
      LocalDate businessDate,
      LocalDateTime startedAt,
      BigDecimal openingFloat,
      LocalDateTime closedAt,
      BigDecimal expectedCash,
      BigDecimal countedCash,
      BigDecimal difference,
      String closeNote,
      Long handoverTo,
      BigDecimal handoverAmount,
      LocalDateTime handoverAcceptedAt,
      String handoverNote,
      ShiftStatus status,
      Long verifiedBy,
      LocalDateTime verifiedAt,
      int version) {}

  /** The closing figures written when a shift is closed. */
  public record Closing(
      LocalDateTime closedAt,
      BigDecimal expectedCash,
      BigDecimal countedCash,
      BigDecimal difference,
      String note,
      Long handoverTo,
      BigDecimal handoverAmount) {}

  private static final String COLUMNS =
      "id, shift_no, user_id, counter, slot_name, business_date, started_at, opening_float,"
          + " closed_at, expected_cash, counted_cash, difference, close_note, handover_to,"
          + " handover_amount, handover_accepted_at, handover_note, status, verified_by,"
          + " verified_at, version";

  private static final int MAX_ROWS = 500;

  private final JdbcClient jdbc;

  ShiftStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Empty when the user already has a running shift: the unique key on active_user_id decides, so
   * two starts at the same moment cannot both win.
   */
  public Optional<Long> insert(
      String shiftNo,
      long userId,
      Counter counter,
      String slotName,
      LocalDate businessDate,
      LocalDateTime at,
      BigDecimal openingFloat) {
    KeyHolder key = new GeneratedKeyHolder();
    try {
      jdbc.sql(
              """
              INSERT INTO shifts (shift_no, user_id, counter, slot_name, business_date,
                started_at, opening_float, status, active_user_id)
              VALUES (:no, :user, :counter, :slot, :day, :at, :float, 'OPEN', :user)
              """)
          .param("no", shiftNo)
          .param("user", userId)
          .param("counter", counter.name())
          .param("slot", slotName)
          .param("day", businessDate)
          .param("at", at)
          .param("float", openingFloat)
          .update(key, "id");
    } catch (DuplicateKeyException e) {
      return Optional.empty();
    }
    return Optional.of(key.getKeyAs(Number.class).longValue());
  }

  public void saveCount(long shiftId, String stage, Map<Integer, Integer> counts) {
    jdbc.sql("DELETE FROM shift_denominations WHERE shift_id = :s AND stage = :st")
        .param("s", shiftId)
        .param("st", stage)
        .update();
    counts.forEach(
        (value, count) -> {
          if (count > 0) {
            jdbc.sql(
                    "INSERT INTO shift_denominations (shift_id, stage, note_value, count)"
                        + " VALUES (:s, :st, :v, :c)")
                .param("s", shiftId)
                .param("st", stage)
                .param("v", value)
                .param("c", count)
                .update();
          }
        });
  }

  /** Note value → count, largest note first. */
  public Map<Integer, Integer> count(long shiftId, String stage) {
    Map<Integer, Integer> counts = new TreeMap<>((a, b) -> b - a);
    jdbc.sql(
            "SELECT note_value, count FROM shift_denominations WHERE shift_id = :s AND stage = :st")
        .param("s", shiftId)
        .param("st", stage)
        .query((rs, row) -> counts.put(rs.getInt(1), rs.getInt(2)))
        .list();
    return counts;
  }

  public Optional<Stored> find(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM shifts WHERE id = :id")
        .param("id", id)
        .query(ShiftStore::stored)
        .optional();
  }

  /** Locks the row for the rest of the transaction, so a payment and a close cannot cross. */
  public Optional<Stored> lock(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM shifts WHERE id = :id FOR UPDATE")
        .param("id", id)
        .query(ShiftStore::stored)
        .optional();
  }

  /** The user's OPEN or HANDOVER_PENDING shift. */
  public Optional<Stored> running(long userId) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM shifts WHERE active_user_id = :u")
        .param("u", userId)
        .query(ShiftStore::stored)
        .optional();
  }

  /** Cash handed to this user and not yet accepted or rejected, oldest first. */
  public List<Stored> handoversWaitingFor(long userId) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM shifts WHERE handover_to = :u AND status = 'HANDOVER_PENDING'"
                + " ORDER BY closed_at")
        .param("u", userId)
        .query(ShiftStore::stored)
        .list();
  }

  /** The latest handover this user accepted on this business day: their next opening float. */
  public Optional<Stored> acceptedBy(long userId, LocalDate day) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM shifts WHERE handover_to = :u AND handover_accepted_at IS NOT NULL"
                + " AND DATE(handover_accepted_at) >= :d ORDER BY handover_accepted_at DESC"
                + " LIMIT 1")
        .param("u", userId)
        .param("d", day)
        .query(ShiftStore::stored)
        .optional();
  }

  public List<Stored> ofUser(long userId) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM shifts WHERE user_id = :u ORDER BY started_at DESC LIMIT 50")
        .param("u", userId)
        .query(ShiftStore::stored)
        .list();
  }

  /** Shifts started in the range, plus every shift still running or waiting (the register). */
  public List<Stored> register(LocalDate from, LocalDate to) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM shifts WHERE business_date BETWEEN :f AND :t"
                + " OR status IN ('OPEN', 'HANDOVER_PENDING') ORDER BY started_at DESC LIMIT "
                + MAX_ROWS)
        .param("f", from)
        .param("t", to)
        .query(ShiftStore::stored)
        .list();
  }

  /** OPEN → CLOSED or HANDOVER_PENDING; false when the shift moved on meanwhile. */
  public boolean close(long id, int version, ShiftStatus to, Closing c) {
    return jdbc.sql(
                """
                UPDATE shifts SET status = :to, closed_at = :at, expected_cash = :expected,
                  counted_cash = :counted, difference = :diff, close_note = :note,
                  handover_to = :handTo, handover_amount = :handAmount, handover_note = NULL,
                  active_user_id = CASE WHEN :to = 'HANDOVER_PENDING' THEN user_id ELSE NULL END,
                  version = version + 1
                WHERE id = :id AND version = :version AND status = 'OPEN'
                """)
            .param("to", to.name())
            .param("at", c.closedAt())
            .param("expected", c.expectedCash())
            .param("counted", c.countedCash())
            .param("diff", c.difference())
            .param("note", c.note())
            .param("handTo", c.handoverTo())
            .param("handAmount", c.handoverAmount())
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  /** HANDOVER_PENDING → HANDED_OVER: the drawer is no longer the sender's. */
  public boolean acceptHandover(long id, int version, LocalDateTime at, String note) {
    return jdbc.sql(
                """
                UPDATE shifts SET status = 'HANDED_OVER', handover_accepted_at = :at,
                  handover_note = :note, active_user_id = NULL, version = version + 1
                WHERE id = :id AND version = :version AND status = 'HANDOVER_PENDING'
                """)
            .param("at", at)
            .param("note", note)
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  /** HANDOVER_PENDING → OPEN: the sender recounts; the old closing figures are cleared. */
  public boolean rejectHandover(long id, int version, String note) {
    return jdbc.sql(
                """
                UPDATE shifts SET status = 'OPEN', closed_at = NULL, expected_cash = NULL,
                  counted_cash = NULL, difference = NULL, close_note = NULL, handover_to = NULL,
                  handover_amount = NULL, handover_note = :note, active_user_id = user_id,
                  version = version + 1
                WHERE id = :id AND version = :version AND status = 'HANDOVER_PENDING'
                """)
            .param("note", note)
            .param("id", id)
            .param("version", version)
            .update()
        == 1;
  }

  public boolean verify(long id, int version, ShiftStatus from, long by, LocalDateTime at) {
    return jdbc.sql(
                """
                UPDATE shifts SET status = 'VERIFIED', verified_by = :by, verified_at = :at,
                  version = version + 1
                WHERE id = :id AND version = :version AND status = :from
                """)
            .param("by", by)
            .param("at", at)
            .param("id", id)
            .param("version", version)
            .param("from", from.name())
            .update()
        == 1;
  }

  private static Stored stored(ResultSet rs, int row) throws SQLException {
    return new Stored(
        rs.getLong("id"),
        rs.getString("shift_no"),
        rs.getLong("user_id"),
        Counter.valueOf(rs.getString("counter")),
        rs.getString("slot_name"),
        rs.getObject("business_date", LocalDate.class),
        rs.getObject("started_at", LocalDateTime.class),
        rs.getBigDecimal("opening_float"),
        rs.getObject("closed_at", LocalDateTime.class),
        rs.getBigDecimal("expected_cash"),
        rs.getBigDecimal("counted_cash"),
        rs.getBigDecimal("difference"),
        rs.getString("close_note"),
        (Long) rs.getObject("handover_to", Long.class),
        rs.getBigDecimal("handover_amount"),
        rs.getObject("handover_accepted_at", LocalDateTime.class),
        rs.getString("handover_note"),
        ShiftStatus.valueOf(rs.getString("status")),
        (Long) rs.getObject("verified_by", Long.class),
        rs.getObject("verified_at", LocalDateTime.class),
        rs.getInt("version"));
  }
}
