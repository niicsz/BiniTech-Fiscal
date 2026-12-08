package com.binitech.fiscal.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

public record SimplesTaxation(LocalDate date, List<Item> items) {

  public SimplesTaxation {
    items = items == null ? List.of() : List.copyOf(items);
  }

  public SimplesTaxation(List<Item> items) {
    this(null, items);
  }

  public boolean fullyCalculated(int itemCount) {
    return items.size() == itemCount && items.stream().allMatch(Item::calculated);
  }

  public Optional<Item> item(int number) {
    return items.stream().filter(item -> item.number() == number).findFirst();
  }

  public boolean hasCalculatedItems() {
    return items.stream().anyMatch(Item::calculated);
  }

  public BigDecimal baseTotal() {
    return sum(Item::base);
  }

  public BigDecimal ibsTotal() {
    return sum(Item::ibsValue);
  }

  public BigDecimal cbsTotal() {
    return sum(Item::cbsValue);
  }

  private BigDecimal sum(Function<Item, BigDecimal> value) {
    return items.stream()
        .filter(Item::calculated)
        .map(value)
        .filter(Objects::nonNull)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  public record Item(
      int number,
      String activity,
      String classTrib,
      BigDecimal base,
      BigDecimal ibsRate,
      BigDecimal ibsValue,
      BigDecimal cbsRate,
      BigDecimal cbsValue) {

    public static Item activityOnly(int number, String activity, String classTrib) {
      return new Item(number, activity, classTrib, null, null, null, null, null);
    }

    public boolean calculated() {
      return base != null && cbsRate != null && cbsValue != null;
    }

    public String cst() {
      return classTrib == null || classTrib.length() < 3 ? null : classTrib.substring(0, 3);
    }
  }
}
