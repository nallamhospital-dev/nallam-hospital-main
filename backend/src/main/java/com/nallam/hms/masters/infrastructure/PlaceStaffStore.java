package com.nallam.hms.masters.infrastructure;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for place_members: who works at which stock place. */
@Repository
public class PlaceStaffStore {

  private final JdbcClient jdbc;

  PlaceStaffStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<Long> members(long locationId) {
    return jdbc.sql("SELECT user_id FROM place_members WHERE location_id = :l ORDER BY added_at")
        .param("l", locationId)
        .query(Long.class)
        .list();
  }

  public List<Long> placesOf(long userId) {
    return jdbc.sql("SELECT location_id FROM place_members WHERE user_id = :u")
        .param("u", userId)
        .query(Long.class)
        .list();
  }

  /** False when the person is already staff there. */
  public boolean add(long locationId, long userId, LocalDateTime at, long by) {
    return jdbc.sql(
                "INSERT IGNORE INTO place_members (location_id, user_id, added_at, added_by)"
                    + " VALUES (:l, :u, :at, :by)")
            .param("l", locationId)
            .param("u", userId)
            .param("at", at)
            .param("by", by)
            .update()
        == 1;
  }

  public boolean remove(long locationId, long userId) {
    return jdbc.sql("DELETE FROM place_members WHERE location_id = :l AND user_id = :u")
            .param("l", locationId)
            .param("u", userId)
            .update()
        == 1;
  }
}
