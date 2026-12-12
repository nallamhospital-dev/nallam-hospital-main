package com.nallam.hms.platform.api.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

/** The kind of a file comes from its bytes, never its name (01-platform §4.10). */
class FileTypeTest {

  private static byte[] zip(String... names) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(out)) {
      for (String name : names) {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(1);
      }
    }
    return out.toByteArray();
  }

  @Test
  void recognisesTheFiveKinds() throws Exception {
    assertThat(FileType.sniff("%PDF-1.7".getBytes(), "x.bin")).contains(FileType.PDF);
    assertThat(FileType.sniff(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}, "x"))
        .contains(FileType.JPG);
    assertThat(
            FileType.sniff(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0}, "x"))
        .contains(FileType.PNG);
    assertThat(FileType.sniff(zip("[Content_Types].xml", "xl/workbook.xml"), "a.xlsx"))
        .contains(FileType.XLSX);
    assertThat(
            FileType.sniff(
                "UHID,Name\nNH-UH-000001,Tést\n".getBytes(StandardCharsets.UTF_8), "a.csv"))
        .contains(FileType.CSV);
  }

  @Test
  void refusesRenamedAndUnknownFiles() throws Exception {
    assertThat(FileType.sniff("<html><script>x</script>".getBytes(), "photo.png")).isEmpty();
    assertThat(FileType.sniff("MZ\u0090\u0000".getBytes(StandardCharsets.ISO_8859_1), "a.pdf"))
        .isEmpty();
    assertThat(FileType.sniff(zip("word/document.xml", "[Content_Types].xml"), "a.xlsx")).isEmpty();
    assertThat(FileType.sniff("a,b\n".getBytes(), "a.txt")).isEmpty();
    assertThat(FileType.sniff(new byte[] {'a', 0, 'b'}, "a.csv")).isEmpty();
    assertThat(FileType.sniff(new byte[] {'a', (byte) 0xC3}, "a.csv")).isEmpty();
  }

  @Test
  void keepsOnlyASafeDisplayName() {
    assertThat(FileStore.cleanName("..\\..\\evil<name>.png", FileType.PNG))
        .isEqualTo("evilname.png");
    assertThat(FileStore.cleanName("/etc/passwd", FileType.PDF)).isEqualTo("passwd.pdf");
    assertThat(FileStore.cleanName(null, FileType.JPG)).isEqualTo("file.jpg");
  }
}
