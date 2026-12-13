package com.nallam.hms.store.application;

import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.error.NotFoundException;
import com.nallam.hms.platform.api.files.FileStore;
import com.nallam.hms.platform.api.files.FileType;
import com.nallam.hms.platform.api.files.StoredFile;
import com.nallam.hms.platform.api.security.CurrentUser;
import com.nallam.hms.platform.api.security.UserNames;
import com.nallam.hms.store.domain.StoreError;
import com.nallam.hms.store.infrastructure.GrnExtrasStore;
import com.nallam.hms.store.infrastructure.GrnStore;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receive-stock drafts and documents (K09 §3, source §7.1): a half-entered bill is kept for its
 * maker, and the invoice copy and delivery photos are added (also later) without touching stock.
 */
@Service
public class GrnExtras {

  static final int MAX_DOCS = 10;
  static final int MAX_DRAFT_CHARS = 200_000;
  private static final JsonMapper JSON = JsonMapper.builder().build();

  public record DraftView(long id, String title, String payload, LocalDateTime updatedAt) {}

  public record DocView(
      long fileId, String kind, String name, LocalDateTime uploadedAt, String by) {}

  private final GrnExtrasStore store;
  private final GrnStore grns;
  private final FileStore files;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final UserNames userNames;
  private final Clock clock;

  GrnExtras(
      GrnExtrasStore store,
      GrnStore grns,
      FileStore files,
      AuditTrail audit,
      CurrentUser currentUser,
      UserNames userNames,
      Clock clock) {
    this.store = store;
    this.grns = grns;
    this.files = files;
    this.audit = audit;
    this.currentUser = currentUser;
    this.userNames = userNames;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<DraftView> drafts() {
    return store.drafts(currentUser.id()).stream()
        .map(d -> new DraftView(d.id(), d.title(), d.payload(), d.updatedAt()))
        .toList();
  }

  /** {@code id} null makes a new draft; the payload is the screen's own data, checked as JSON. */
  @Transactional
  public DraftView save(Long id, String title, String payload) {
    String t = Receiving.tidy(title, 120);
    if (payload == null || payload.length() > MAX_DRAFT_CHARS) {
      throw new BusinessRuleException(StoreError.BATCH_ACTION, "The draft is too large");
    }
    try {
      JSON.readTree(payload);
    } catch (RuntimeException e) {
      throw new BusinessRuleException(StoreError.BATCH_ACTION, "The draft could not be read");
    }
    LocalDateTime now = LocalDateTime.now(clock);
    long me = currentUser.id();
    long saved;
    if (id == null) {
      saved = store.insertDraft(me, t == null ? "Draft" : t, payload, now);
    } else if (store.updateDraft(id, me, t == null ? "Draft" : t, payload, now)) {
      saved = id;
    } else {
      throw new NotFoundException();
    }
    return store
        .draft(saved, me)
        .map(d -> new DraftView(d.id(), d.title(), d.payload(), d.updatedAt()))
        .orElseThrow();
  }

  @Transactional
  public void discard(long id) {
    if (!store.deleteDraft(id, currentUser.id())) {
      throw new NotFoundException();
    }
  }

  @Transactional
  public List<DocView> upload(long grnId, String kind, String name, byte[] bytes) {
    grns.find(grnId).orElseThrow(NotFoundException::new);
    if (!"INVOICE".equals(kind) && !"PHOTO".equals(kind)) {
      throw new BusinessRuleException(
          StoreError.BATCH_ACTION, "Say whether this is the invoice or a photo");
    }
    if (store.docCount(grnId) >= MAX_DOCS) {
      throw new BusinessRuleException(
          StoreError.BATCH_ACTION, "A bill can have at most 10 documents");
    }
    StoredFile f =
        files.save(
            "GRN_DOCUMENT",
            name,
            bytes,
            Set.of(FileType.PDF, FileType.JPG, FileType.PNG),
            currentUser.id(),
            "GRN",
            Long.toString(grnId));
    store.addDoc(grnId, f.id(), kind, LocalDateTime.now(clock), currentUser.id());
    audit.record(
        "GRN_DOCUMENT_ADDED", "GRN", Long.toString(grnId), Map.of("fileId", f.id(), "kind", kind));
    return docs(grnId);
  }

  @Transactional(readOnly = true)
  public List<DocView> docs(long grnId) {
    List<GrnExtrasStore.Doc> rows = store.docs(grnId);
    Map<Long, String> names =
        rows.isEmpty()
            ? Map.of()
            : userNames.of(rows.stream().map(GrnExtrasStore.Doc::uploadedBy).distinct().toList());
    return rows.stream()
        .map(
            d ->
                new DocView(
                    d.fileId(),
                    d.kind(),
                    d.name(),
                    d.uploadedAt(),
                    names.getOrDefault(d.uploadedBy(), "")))
        .toList();
  }

  /** Only a file that belongs to this bill. */
  @Transactional(readOnly = true)
  public FileStore.Opened open(long grnId, long fileId) {
    if (store.docs(grnId).stream().noneMatch(d -> d.fileId() == fileId)) {
      throw new NotFoundException();
    }
    return files.open(fileId).orElseThrow(NotFoundException::new);
  }
}
