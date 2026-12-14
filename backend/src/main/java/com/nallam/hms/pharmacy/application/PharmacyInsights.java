package com.nallam.hms.pharmacy.application;

import com.nallam.hms.pharmacy.infrastructure.SaleStore;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Purchase cost against sales value per day, registered vs walk-in (K10 §12, [CLIENT]). */
@Service
public class PharmacyInsights {

  private final SaleStore store;

  PharmacyInsights(SaleStore store) {
    this.store = store;
  }

  @Transactional(readOnly = true)
  public PharmacyViews.Insights between(LocalDate from, LocalDate to) {
    List<PharmacyViews.Day> days =
        store.days(from, to).stream()
            .map(
                d ->
                    new PharmacyViews.Day(
                        d.day(),
                        d.bills(),
                        d.sales(),
                        d.cost(),
                        d.sales().subtract(d.cost()),
                        d.registered(),
                        d.walkIn()))
            .toList();
    BigDecimal sales = sum(days.stream().map(PharmacyViews.Day::sales).toList());
    BigDecimal cost = sum(days.stream().map(PharmacyViews.Day::cost).toList());
    return new PharmacyViews.Insights(
        from,
        to,
        sales,
        cost,
        sales.subtract(cost),
        sum(days.stream().map(PharmacyViews.Day::registered).toList()),
        sum(days.stream().map(PharmacyViews.Day::walkIn).toList()),
        days.stream().mapToLong(PharmacyViews.Day::bills).sum(),
        days,
        store.topItems(from, to, 10).stream()
            .map(
                i ->
                    new PharmacyViews.TopItem(
                        i.itemName(), i.qty(), i.sales(), i.cost(), i.sales().subtract(i.cost())))
            .toList());
  }

  private static BigDecimal sum(List<BigDecimal> values) {
    return values.stream().reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
  }
}
