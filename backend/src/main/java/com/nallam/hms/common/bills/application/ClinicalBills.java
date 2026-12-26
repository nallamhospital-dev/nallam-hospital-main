package com.nallam.hms.common.bills.application;

import com.nallam.hms.common.bills.api.BillKind;
import com.nallam.hms.common.bills.api.BillService;
import com.nallam.hms.common.bills.domain.BillError;
import com.nallam.hms.common.bills.domain.BillRules;
import com.nallam.hms.common.bills.domain.BillStatus;
import com.nallam.hms.common.bills.infrastructure.BillStore;
import com.nallam.hms.masters.api.LabTestCatalog;
import com.nallam.hms.patient.api.PatientDirectory;
import com.nallam.hms.patient.api.PatientRef;
import com.nallam.hms.platform.api.audit.AuditTrail;
import com.nallam.hms.platform.api.businessdate.BusinessDateService;
import com.nallam.hms.platform.api.error.BusinessRuleException;
import com.nallam.hms.platform.api.numbers.NumberKey;
import com.nallam.hms.platform.api.numbers.NumberService;
import com.nallam.hms.platform.api.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link BillService}: OP consultation and advised-test bills (D-053). */
@Service
class ClinicalBills implements BillService {

  private static final Set<BillKind> KINDS = Set.of(BillKind.CONSULTATION, BillKind.SERVICES);

  private final BillStore store;
  private final HospitalBilling billing;
  private final PatientDirectory patients;
  private final LabTestCatalog labTests;
  private final NumberService numbers;
  private final BusinessDateService businessDate;
  private final AuditTrail audit;
  private final CurrentUser currentUser;
  private final Clock clock;

  ClinicalBills(
      BillStore store,
      HospitalBilling billing,
      PatientDirectory patients,
      LabTestCatalog labTests,
      NumberService numbers,
      BusinessDateService businessDate,
      AuditTrail audit,
      CurrentUser currentUser,
      Clock clock) {
    this.store = store;
    this.billing = billing;
    this.patients = patients;
    this.labTests = labTests;
    this.numbers = numbers;
    this.businessDate = businessDate;
    this.audit = audit;
    this.currentUser = currentUser;
    this.clock = clock;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public BillRef create(NewBill in) {
    if (!KINDS.contains(in.kind())) {
      throw new IllegalArgumentException("Only consultation and service bills come from here");
    }
    PatientRef patient =
        patients
            .byId(in.patientId())
            .orElseThrow(() -> new BusinessRuleException(BillError.UNKNOWN_PATIENT));
    BillRules.checkLineCount(in.lines() == null ? 0 : in.lines().size());
    List<BillStore.Line> lines = new ArrayList<>();
    int no = 1;
    for (Line l : in.lines()) {
      BillRules.checkQty(no, l.qty());
      lines.add(
          new BillStore.Line(
              no,
              l.tariffId(),
              l.code(),
              l.name(),
              l.group(),
              l.qty(),
              l.rate(),
              BillRules.amount(l.qty(), l.rate())));
      no++;
    }
    BillRules.Totals t =
        BillRules.totals(lines.stream().map(BillStore.Line::amount).toList(), BigDecimal.ZERO);
    LocalDate day = businessDate.today();
    Set<Long> tariffIds = in.lines().stream().map(Line::tariffId).collect(Collectors.toSet());
    boolean onlyLab = labTests.byTariffIds(tariffIds).size() == tariffIds.size();
    String billNo = numbers.next(onlyLab ? NumberKey.LAB_BILL : NumberKey.OPD_BILL, day);
    long id =
        store.insert(
            new BillStore.NewHeader(
                billNo,
                in.kind(),
                patient.id(),
                patient.uhid(),
                patient.fullName(),
                patient.gender(),
                patient.ageText(),
                patient.mobile(),
                in.doctorId() == null ? "PATIENT" : "DOCTOR",
                null,
                t.gross(),
                t.discount(),
                null,
                t.net(),
                t.roundOff(),
                t.payable(),
                BillStatus.UNPAID,
                LocalDateTime.now(clock),
                currentUser.id(),
                day),
            lines);
    if (in.doctorId() != null) {
      store.setDoctor(id, in.doctorId());
    }
    audit.record(
        "BILL_CREATED",
        "BILL",
        Long.toString(id),
        Map.of(
            "billNo", billNo,
            "kind", in.kind().name(),
            "lines", lines.size(),
            "payable", t.payable().toPlainString()));
    if (in.payment() != null && !in.payment().isEmpty()) {
      billing.collect(id, in.payment());
    }
    return byIds(List.of(id)).getFirst();
  }

  @Override
  @Transactional(readOnly = true)
  public List<BillRef> byIds(Collection<Long> ids) {
    return ids.stream()
        .distinct()
        .map(store::find)
        .flatMap(java.util.Optional::stream)
        .map(
            h ->
                new BillRef(
                    h.id(),
                    h.billNo(),
                    h.payable(),
                    h.paid(),
                    h.status().name(),
                    h.status() == BillStatus.PAID))
        .toList();
  }
}
