package com.nallam.hms.masters.application;

import com.nallam.hms.masters.api.DoctorCatalog;
import com.nallam.hms.masters.infrastructure.ClinicalStore;
import com.nallam.hms.masters.infrastructure.TariffStore;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link DoctorCatalog} over the masters' own stores. */
@Service
class DoctorLookup implements DoctorCatalog {

  private final ClinicalStore clinical;
  private final TariffStore tariff;

  DoctorLookup(ClinicalStore clinical, TariffStore tariff) {
    this.clinical = clinical;
    this.tariff = tariff;
  }

  @Override
  @Transactional(readOnly = true)
  public List<DoctorRef> doctors() {
    return refs(clinical.doctors());
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<DoctorRef> doctor(long id) {
    return clinical.doctor(id).map(d -> refs(List.of(d)).getFirst());
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<String> phone(long id) {
    return clinical.doctor(id).map(d -> d.phone()).filter(x -> !x.isBlank());
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<DoctorRef> byUser(long userId) {
    return clinical.doctors().stream()
        .filter(d -> Objects.equals(d.userId(), userId))
        .findFirst()
        .map(d -> refs(List.of(d)).getFirst());
  }

  private List<DoctorRef> refs(List<ClinicalStore.Doctor> list) {
    Map<Long, ClinicalStore.Department> departments =
        clinical.departments().stream()
            .collect(Collectors.toMap(ClinicalStore.Department::id, Function.identity()));
    Map<Long, List<ClinicalStore.Schedule>> schedules = clinical.schedules();
    Set<Long> tariffIds = new HashSet<>();
    list.forEach(
        d -> {
          tariffIds.add(d.feeNewTariffId());
          tariffIds.add(d.feeRevisitTariffId());
        });
    Map<Long, BigDecimal> rates =
        tariff.byIds(tariffIds).stream()
            .collect(Collectors.toMap(TariffStore.Row::id, TariffStore.Row::rate));
    return list.stream()
        .map(
            d -> {
              ClinicalStore.Department dep = departments.get(d.departmentId());
              return new DoctorRef(
                  d.id(),
                  d.userId(),
                  d.name(),
                  d.qualification(),
                  d.registrationNo(),
                  d.departmentId(),
                  dep == null ? "" : dep.code(),
                  dep == null ? "" : dep.name(),
                  d.room(),
                  d.feeNewTariffId(),
                  rates.getOrDefault(d.feeNewTariffId(), BigDecimal.ZERO),
                  d.feeRevisitTariffId(),
                  rates.getOrDefault(d.feeRevisitTariffId(), BigDecimal.ZERO),
                  d.active(),
                  schedules.getOrDefault(d.id(), List.of()).stream()
                      .map(s -> new Slot(s.weekday(), s.start(), s.end()))
                      .toList());
            })
        .toList();
  }
}
