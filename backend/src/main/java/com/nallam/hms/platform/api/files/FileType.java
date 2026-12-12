package com.nallam.hms.platform.api.files;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The five kinds of file the system accepts (01-platform §4.10). The kind is decided from the
 * bytes, never from the name or the browser's claim, so a renamed program or web page is refused.
 */
public enum FileType {
  PDF("application/pdf", "pdf"),
  JPG("image/jpeg", "jpg"),
  PNG("image/png", "png"),
  XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
  CSV("text/csv", "csv");

  private static final byte[] PDF_MAGIC = {'%', 'P', 'D', 'F', '-'};
  private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
  private static final byte[] JPG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
  private static final byte[] ZIP_MAGIC = {'P', 'K', 0x03, 0x04};
  private static final int MAX_ZIP_ENTRIES_CHECKED = 200;
  private static final int CSV_BYTES_CHECKED = 64 * 1024;

  private final String mimeType;
  private final String extension;

  FileType(String mimeType, String extension) {
    this.mimeType = mimeType;
    this.extension = extension;
  }

  public String mimeType() {
    return mimeType;
  }

  public String extension() {
    return extension;
  }

  /** What the bytes really are; empty when they are none of the five. */
  public static Optional<FileType> sniff(byte[] bytes, String originalName) {
    if (startsWith(bytes, PDF_MAGIC)) {
      return Optional.of(PDF);
    }
    if (startsWith(bytes, PNG_MAGIC)) {
      return Optional.of(PNG);
    }
    if (startsWith(bytes, JPG_MAGIC)) {
      return Optional.of(JPG);
    }
    if (startsWith(bytes, ZIP_MAGIC)) {
      return isWorkbook(bytes) ? Optional.of(XLSX) : Optional.empty();
    }
    // Plain text has no signature: only a .csv name with clean UTF-8 text and no binary bytes.
    if (originalName != null
        && originalName.toLowerCase(java.util.Locale.ROOT).endsWith(".csv")
        && isPlainText(bytes)) {
      return Optional.of(CSV);
    }
    return Optional.empty();
  }

  private static boolean startsWith(byte[] bytes, byte[] magic) {
    return bytes.length >= magic.length && Arrays.equals(Arrays.copyOf(bytes, magic.length), magic);
  }

  /** An Excel workbook is a zip with [Content_Types].xml and an xl/ folder. */
  private static boolean isWorkbook(byte[] bytes) {
    boolean types = false;
    boolean workbook = false;
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
      ZipEntry entry;
      int seen = 0;
      while ((entry = zip.getNextEntry()) != null && seen++ < MAX_ZIP_ENTRIES_CHECKED) {
        String name = entry.getName();
        types |= "[Content_Types].xml".equals(name);
        workbook |= name.startsWith("xl/");
        if (types && workbook) {
          return true;
        }
      }
    } catch (IOException | IllegalArgumentException e) {
      return false;
    }
    return false;
  }

  private static boolean isPlainText(byte[] bytes) {
    int length = Math.min(bytes.length, CSV_BYTES_CHECKED);
    for (int i = 0; i < length; i++) {
      int b = bytes[i] & 0xFF;
      boolean control = b < 0x20 && b != '\t' && b != '\n' && b != '\r';
      if (control || b == 0x7F) {
        return false;
      }
    }
    try {
      StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes, 0, length));
      return true;
    } catch (CharacterCodingException e) {
      // A multi-byte letter cut at the checked length is still text.
      return length < bytes.length;
    }
  }
}
