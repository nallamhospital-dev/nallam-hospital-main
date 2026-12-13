package com.nallam.hms.store.infrastructure;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** SQL for grn_drafts and grn_files; the only class that touches them. */
@Repository
public class GrnExtrasStore {

  public record Draft(
      long id, long createdBy, String title, String payload, LocalDateTime updatedAt) {}

  public record Doc(
      long fileId, String kind, String name, LocalDateTime uploadedAt, long uploadedBy) {}

  private final JdbcClient jdbc;

  GrnExtrasStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<Draft> drafts(long userId) {
    return jdbc.sql(
            "SELECT id, created_by, title, payload, updated_at FROM grn_drafts WHERE created_by = :u"
                + " ORDER BY updated_at DESC LIMIT 50")
        .param("u", userId)
        .query(
            (rs, row) ->
                new Draft(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getObject(5, LocalDateTime.class)))
        .list();
  }

  public Optional<Draft> draft(long id, long userId) {
    return drafts(userId).stream().filter(d -> d.id() == id).findFirst();
  }

  public long insertDraft(long userId, String title, String payload, LocalDateTime at) {
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.sql(
            "INSERT INTO grn_drafts (created_by, title, payload, updated_at) VALUES (:u, :t, CAST(:p AS JSON), :at)")
        .param("u", userId)
        .param("t", title)
        .param("p", payload)
        .param("at", at)
        .update(key, "id");
    return key.getKeyAs(Number.class).longValue();
  }

  public boolean updateDraft(long id, long userId, String title, String payload, LocalDateTime at) {
    return jdbc.sql(
                "UPDATE grn_drafts SET title = :t, payload = CAST(:p AS JSON), updated_at = :at"
                    + " WHERE id = :id AND created_by = :u")
            .param("t", title)
            .param("p", payload)
            .param("at", at)
            .param("id", id)
            .param("u", userId)
            .update()
        == 1;
  }

  public boolean deleteDraft(long id, long userId) {
    return jdbc.sql("DELETE FROM grn_drafts WHERE id = :id AND created_by = :u")
            .param("id", id)
            .param("u", userId)
            .update()
        == 1;
  }

  public void addDoc(long grnId, long fileId, String kind, LocalDateTime at, long by) {
    jdbc.sql(
            "INSERT INTO grn_files (grn_id, file_id, kind, uploaded_at, uploaded_by) VALUES (:g, :f, :k, :at, :by)")
        .param("g", grnId)
        .param("f", fileId)
        .param("k", kind)
        .param("at", at)
        .param("by", by)
        .update();
  }

  public List<Doc> docs(long grnId) {
    return jdbc.sql(
            "SELECT g.file_id, g.kind, f.name, g.uploaded_at, g.uploaded_by FROM grn_files g"
                + " JOIN files f ON f.id = g.file_id WHERE g.grn_id = :g ORDER BY g.uploaded_at")
        .param("g", grnId)
        .query(
            (rs, row) ->
                new Doc(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getObject(4, LocalDateTime.class),
                    rs.getLong(5)))
        .list();
  }

  public long docCount(long grnId) {
    return jdbc.sql("SELECT COUNT(*) FROM grn_files WHERE grn_id = :g")
        .param("g", grnId)
        .query(Long.class)
        .single();
  }
}
