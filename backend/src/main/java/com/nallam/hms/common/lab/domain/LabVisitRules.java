package com.nallam.hms.common.lab.domain;

import com.nallam.hms.common.lab.api.LabVisits.CameBy;
import com.nallam.hms.common.lab.api.LabVisits.Consent;
import com.nallam.hms.common.lab.api.LabVisits.Request;
import com.nallam.hms.masters.api.LabTestCatalog.LabTestRef;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The counter's rules for lab tests (07-lab.md B-2, B-5 … B-9). Pure, so table-tested. */
public final class LabVisitRules {

  private static final int PREGNANCY_FROM = 12;
  private static final int PREGNANCY_TO = 55;

  /** Tests that may share one tube. */
  public record TubeKind(String container, String sampleType) {}

  private LabVisitRules() {}

  public static void check(CameBy cameBy, Request request, Collection<LabTestRef> tests) {
    if (cameBy == CameBy.OUTSIDE && (request == null || request.prescriptionFileId() == null)) {
      throw new BusinessRuleException(LabError.PRESCRIPTION_NEEDED);
    }
    if (cameBy == CameBy.SELF) {
      tests.stream()
          .filter(LabTestRef::rxRequired)
          .findFirst()
          .ifPresent(
              t -> {
                throw new BusinessRuleException(LabError.NO_SELF_REQUEST, t.name());
              });
    }
    String names = consentNames(tests);
    if (!names.isEmpty() && (request == null || !complete(request.consent()))) {
      throw new BusinessRuleException(LabError.CONSENT, names);
    }
  }

  public static boolean complete(Consent c) {
    return c != null
        && c.counsellor() != null
        && !c.counsellor().isBlank()
        && c.preTestDone()
        && c.signed();
  }

  public static String consentNames(Collection<LabTestRef> tests) {
    return tests.stream()
        .filter(LabTestRef::consentRequired)
        .map(LabTestRef::name)
        .distinct()
        .collect(Collectors.joining(", "));
  }

  /** The answer is kept only where the question makes sense. */
  public static Boolean pregnancy(
      String gender, int ageYears, Collection<LabTestRef> tests, Boolean answer) {
    boolean asked =
        "F".equals(gender)
            && ageYears >= PREGNANCY_FROM
            && ageYears <= PREGNANCY_TO
            && tests.stream().anyMatch(LabTestRef::pregnancyRange);
    return asked ? answer : null;
  }

  /**
   * One tube per container and sample type, in bill order: urine and stool use the same cup, and
   * fasting and after-food sugar the same tube, but they are never collected into one.
   */
  public static <T> Map<TubeKind, List<T>> tubes(
      List<T> items, java.util.function.Function<T, LabTestRef> test) {
    return items.stream()
        .collect(
            Collectors.groupingBy(
                i -> new TubeKind(test.apply(i).container(), test.apply(i).sampleType()),
                LinkedHashMap::new,
                Collectors.toList()));
  }
}
