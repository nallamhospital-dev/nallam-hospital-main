package com.nallam.hms.store.web;

import com.nallam.hms.platform.api.files.FileResponses;
import com.nallam.hms.store.application.GrnExtras;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.List;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Receive-stock drafts and documents (K09 §3). */
@RestController
@RequestMapping("/api/v1/store")
class GrnExtrasController {

  record DraftForm(@Size(max = 120) String title, @NotNull String payload) {}

  private final GrnExtras extras;

  GrnExtrasController(GrnExtras extras) {
    this.extras = extras;
  }

  @GetMapping("/grn-drafts")
  @PreAuthorize("hasAuthority('grn.create')")
  List<GrnExtras.DraftView> drafts() {
    return extras.drafts();
  }

  @PostMapping("/grn-drafts")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAuthority('grn.create')")
  GrnExtras.DraftView create(@Valid @RequestBody DraftForm f) {
    return extras.save(null, f.title(), f.payload());
  }

  @PutMapping("/grn-drafts/{id}")
  @PreAuthorize("hasAuthority('grn.create')")
  GrnExtras.DraftView update(@PathVariable long id, @Valid @RequestBody DraftForm f) {
    return extras.save(id, f.title(), f.payload());
  }

  @DeleteMapping("/grn-drafts/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAuthority('grn.create')")
  void discard(@PathVariable long id) {
    extras.discard(id);
  }

  @PostMapping(path = "/grns/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @PreAuthorize("hasAuthority('grn.create')")
  List<GrnExtras.DocView> upload(
      @PathVariable long id,
      @RequestParam("kind") @Size(max = 8) String kind,
      @RequestParam("file") MultipartFile file)
      throws IOException {
    return extras.upload(id, kind, file.getOriginalFilename(), file.getBytes());
  }

  @GetMapping("/grns/{id}/documents")
  @PreAuthorize("hasAuthority('grn.view')")
  List<GrnExtras.DocView> docs(@PathVariable long id) {
    return extras.docs(id);
  }

  @GetMapping("/grns/{id}/documents/{fileId}")
  @PreAuthorize("hasAuthority('grn.view')")
  ResponseEntity<Resource> open(@PathVariable long id, @PathVariable long fileId) {
    return FileResponses.sendPrivate(extras.open(id, fileId));
  }
}
