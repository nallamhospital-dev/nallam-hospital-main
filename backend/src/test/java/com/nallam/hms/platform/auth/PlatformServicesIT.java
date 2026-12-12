package com.nallam.hms.platform.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nallam.hms.MutableClock;
import com.nallam.hms.TestcontainersConfiguration;
import com.nallam.hms.platform.api.notifications.Notice;
import com.nallam.hms.platform.api.notifications.NotificationService;
import com.nallam.hms.platform.settings.SettingsCache;
import com.nallam.hms.platform.user.PasswordService;
import com.nallam.hms.platform.user.RoleRepository;
import com.nallam.hms.platform.user.UserAccount;
import com.nallam.hms.platform.user.UserAccountRepository;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** Step 1.8: business date, the bell, files (01-platform §4.8–4.10, Phase 1 "done when"). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PlatformServicesIT {

  private static final String LOGIN = "/api/v1/auth/login";
  private static final String BELL = "/api/v1/notifications";

  /** The smallest valid PNG: 1×1 pixel. */
  private static final byte[] PNG =
      java.util.HexFormat.of()
          .parseHex(
              "89504e470d0a1a0a0000000d4948445200000001000000010806000000"
                  + "1f15c4890000000d49444154789c6360000002000001e221bc330000000049454e44ae426082");

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired SettingsCache settingsCache;
  @Autowired UserAccountRepository users;
  @Autowired RoleRepository roles;
  @Autowired PasswordService passwords;
  @Autowired TransactionTemplate tx;
  @Autowired NotificationService notifications;

  private TestAccounts accounts;

  @BeforeEach
  void setUp() {
    accounts = new TestAccounts(users, roles, passwords, tx, jdbc, clock);
    accounts.allowLoopbackNetwork();
    jdbc.sql(
            "UPDATE settings SET value = CAST('false' AS JSON) WHERE setting_key = 'security.twoStepRequired'")
        .update();
    settingsCache.clear();
  }

  @AfterEach
  void restore() {
    jdbc.sql(
            "UPDATE settings SET value = CAST('true' AS JSON) WHERE setting_key = 'security.twoStepRequired'")
        .update();
    settingsCache.clear();
    jdbc.sql("UPDATE settings SET value = CAST('5' AS JSON) WHERE setting_key = 'files.maxSizeMB'")
        .update();
    settingsCache.clear();
    jdbc.sql(
            "UPDATE settings SET value = CAST('0' AS JSON) WHERE setting_key = 'pharmacy.businessDayStartHour'")
        .update();
    settingsCache.clear();
  }

  private Browser signedIn(UserAccount user) throws Exception {
    Browser browser = new Browser(mvc);
    browser
        .openSignInPage()
        .post(LOGIN, Map.of("username", user.getUsername(), "password", TestAccounts.PASSWORD))
        .andExpect(status().isOk());
    return browser;
  }

  private static <T> T read(ResultActions result, String path) throws Exception {
    return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
  }

  @Test
  void theBellShowsAMessageSentToARoleAndOnlyToThatRole() throws Exception {
    UserAccount lab = accounts.create("LAB");
    UserAccount reception = accounts.create("RECEPTION");
    String ref = "T-" + System.nanoTime();
    long id =
        tx.execute(
            s ->
                notifications.send(
                    Notice.toRoles(
                            "TEST_SAMPLE_WAITING",
                            Notice.Severity.WARNING,
                            "Sample waiting",
                            "Order " + ref + " has a sample waiting.",
                            Set.of("LAB"))
                        .about("ORDER", ref)));

    Browser labBrowser = signedIn(lab);
    ResultActions inbox = labBrowser.get(BELL + "?limit=50").andExpect(status().isOk());
    List<Integer> mine = read(inbox, "$.items[?(@.refId == '" + ref + "')].id");
    assertThat(mine).containsExactly((int) id);
    int unread = read(inbox, "$.unread");
    assertThat(unread).isPositive();

    Browser receptionBrowser = signedIn(reception);
    List<Integer> theirs =
        read(receptionBrowser.get(BELL + "?limit=100"), "$.items[?(@.refId == '" + ref + "')].id");
    assertThat(theirs).isEmpty();
    receptionBrowser.post(BELL + "/" + id + "/read").andExpect(status().isNotFound());

    labBrowser.post(BELL + "/" + id + "/read").andExpect(status().isNoContent());
    int after = read(labBrowser.get(BELL), "$.unread");
    assertThat(after).isEqualTo(unread - 1);

    tx.executeWithoutResult(s -> notifications.close("TEST_SAMPLE_WAITING", ref));
    List<Integer> closed =
        read(labBrowser.get(BELL + "?limit=50"), "$.items[?(@.refId == '" + ref + "')].id");
    assertThat(closed).isEmpty();
  }

  @Test
  void aLockedAccountReachesTheOwnersBell() throws Exception {
    UserAccount owner = accounts.create("SUPER_ADMIN");
    UserAccount nurse = accounts.create("NURSE");
    Browser stranger = new Browser(mvc).openSignInPage();
    for (int i = 0; i < 5; i++) {
      stranger.post(LOGIN, Map.of("username", nurse.getUsername(), "password", "wrong-" + i));
    }
    Browser ownerBrowser = signedIn(owner);
    List<String> titles =
        read(
            ownerBrowser.get(BELL + "?limit=100"),
            "$.items[?(@.refId == '" + nurse.getId() + "' && @.type == 'ACCOUNT_LOCKED')].title");
    assertThat(titles).containsExactly("Account locked: " + nurse.getUsername());
    signedIn(accounts.create("NURSE")).get(BELL).andExpect(status().isOk());
  }

  @Test
  void theLiveLineNeedsASignedInUser() throws Exception {
    new Browser(mvc).get("/api/v1/events/stream").andExpect(status().isUnauthorized());
    Browser lab = signedIn(accounts.create("LAB"));
    lab.get("/api/v1/events/stream").andExpect(request().asyncStarted());
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void aRefusedLiveLineIsAnsweredWithoutAFailureInTheLog(CapturedOutput log) throws Exception {
    mvc.perform(get("/api/v1/events/stream").accept(MediaType.TEXT_EVENT_STREAM))
        .andExpect(status().isUnauthorized());
    assertThat(log.getOut()).doesNotContain("Failure in @ExceptionHandler");
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void aLiveLineThatRunsOutEndsQuietly(CapturedOutput log) throws Exception {
    Browser lab = signedIn(accounts.create("LAB"));
    MvcResult line =
        lab.getLiveLine("/api/v1/events/stream").andExpect(request().asyncStarted()).andReturn();
    MockAsyncContext context = (MockAsyncContext) line.getRequest().getAsyncContext();
    for (AsyncListener listener : context.getListeners()) {
      listener.onTimeout(new AsyncEvent(context));
    }
    mvc.perform(asyncDispatch(line));
    assertThat(log.getOut())
        .doesNotContain("Failure in @ExceptionHandler")
        .doesNotContain("AsyncRequestTimeoutException");
  }

  @Test
  void theBellCheckingByItselfDoesNotKeepAnIdleSessionAlive() throws Exception {
    Browser lab = signedIn(accounts.create("LAB"));
    clock.advance(Duration.ofMinutes(20));
    lab.getInBackground(BELL).andExpect(status().isOk());
    clock.advance(Duration.ofMinutes(11));
    lab.getInBackground(BELL)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));

    Browser busy = signedIn(accounts.create("LAB"));
    clock.advance(Duration.ofMinutes(20));
    busy.get("/api/v1/auth/me").andExpect(status().isOk());
    clock.advance(Duration.ofMinutes(20));
    busy.get("/api/v1/auth/me").andExpect(status().isOk());
  }

  @Test
  void workBeforeTheStartHourBelongsToTheDayBefore() throws Exception {
    jdbc.sql(
            "UPDATE settings SET value = CAST('6' AS JSON) WHERE setting_key = 'pharmacy.businessDayStartHour'")
        .update();
    settingsCache.clear();
    Browser lab = signedIn(accounts.create("LAB"));
    String date = read(lab.get("/api/v1/auth/me"), "$.businessDate");
    ZonedDateTime now = ZonedDateTime.now(clock);
    assertThat(LocalDate.parse(date)).isEqualTo(now.minusHours(6).toLocalDate());
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM business_days WHERE business_date = :d")
                .param("d", LocalDate.parse(date))
                .query(Integer.class)
                .single())
        .isEqualTo(1);
  }

  @Test
  void aSignatureIsCheckedByItsContentAndServedSafely() throws Exception {
    UserAccount owner = accounts.create("SUPER_ADMIN");
    UserAccount doctor = accounts.create("DOCTOR");
    Browser ownerBrowser = signedIn(owner);
    String path = "/api/v1/users/" + doctor.getId() + "/signature";

    ownerBrowser
        .upload(path, "sign.png", "<html><script>alert(1)</script></html>".getBytes())
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("FILE_TYPE_NOT_ALLOWED"));
    ownerBrowser
        .upload(path, "sign.pdf", "%PDF-1.7 tiny".getBytes())
        .andExpect(jsonPath("$.code").value("FILE_TYPE_NOT_ALLOWED"));
    ownerBrowser.upload(path, "", new byte[0]).andExpect(jsonPath("$.code").value("FILE_EMPTY"));

    ownerBrowser
        .upload(path, "..\\..\\evil<name>.png", PNG)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hasSignature").value(true));
    ownerBrowser
        .get(path)
        .andExpect(status().isOk())
        .andExpect(header().string("Content-Type", "image/png"))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(
            header()
                .string(
                    "Content-Disposition", org.hamcrest.Matchers.containsString("evilname.png")))
        .andExpect(
            header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    assertThat(accounts.auditCount(owner.getId(), "SIGNATURE_CHANGED")).isEqualTo(1);

    signedIn(accounts.create("RECEPTION")).get(path).andExpect(status().isForbidden());

    ownerBrowser.delete(path).andExpect(jsonPath("$.hasSignature").value(false));
    ownerBrowser.get(path).andExpect(status().isNotFound());
  }

  @Test
  void anUploadOverTheSizeLimitIsRefused() throws Exception {
    jdbc.sql("UPDATE settings SET value = CAST('1' AS JSON) WHERE setting_key = 'files.maxSizeMB'")
        .update();
    settingsCache.clear();
    Browser ownerBrowser = signedIn(accounts.create("SUPER_ADMIN"));
    UserAccount doctor = accounts.create("DOCTOR");
    byte[] big = new byte[1024 * 1024 + 10];
    System.arraycopy(PNG, 0, big, 0, PNG.length);
    ownerBrowser
        .upload("/api/v1/users/" + doctor.getId() + "/signature", "big.png", big)
        .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
  }

  @Test
  void theLogoIsPartOfTheAppAndCannotBeUploaded() throws Exception {
    Browser ownerBrowser = signedIn(accounts.create("SUPER_ADMIN"));
    ownerBrowser
        .upload("/api/v1/settings/hospital/logo", "logo.png", PNG)
        .andExpect(status().isNotFound());
    ownerBrowser.delete("/api/v1/settings/hospital/logo").andExpect(status().isNotFound());
    new Browser(mvc)
        .get("/api/v1/settings/branding")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$['hospital.logo']").doesNotExist());
    mvc.perform(get("/api/v1/settings/branding/logo")).andExpect(status().isUnauthorized());
    assertThat(
            jdbc.sql("SELECT COUNT(*) FROM settings WHERE setting_key = 'hospital.logoFileId'")
                .query(Long.class)
                .single())
        .isZero();
  }

  /** Built here so the test needs no binary fixture file. */
  static byte[] tinyWorkbook() throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(out)) {
      zip.putNextEntry(new ZipEntry("[Content_Types].xml"));
      zip.write("<Types/>".getBytes());
      zip.putNextEntry(new ZipEntry("xl/workbook.xml"));
      zip.write("<workbook/>".getBytes());
    }
    return out.toByteArray();
  }
}
