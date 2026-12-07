package com.binitech.fiscal.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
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

  public SimplesTaxation mirror(List<SaleSnapshot.Item> sold, List<SaleSnapshot.Item> returned) {
    List<Item> mirrored = new ArrayList<>();
    for (int index = 0; index < returned.size(); index++) {
      mirrorItem(index + 1, returned.get(index), sold).ifPresent(mirrored::add);
    }
    return new SimplesTaxation(date, mirrored);
  }

  private Optional<Item> mirrorItem(
      int number, SaleSnapshot.Item returned, List<SaleSnapshot.Item> sold) {
    if (returned.code() == null) {
      return Optional.empty();
    }
    List<Item> originals = new ArrayList<>();
    BigDecimal soldQuantity = BigDecimal.ZERO;
    for (int index = 0; index < sold.size(); index++) {
      SaleSnapshot.Item line = sold.get(index);
      Optional<Item> tax = item(index + 1);
      if (returned.code().equals(line.code()) && tax.isPresent()) {
        originals.add(tax.get());
        soldQuantity =
            soldQuantity.add(line.quantity() == null ? BigDecimal.ZERO : line.quantity());
      }
    }
    if (originals.isEmpty()) {
      return Optional.empty();
    }
    Item first = originals.getFirst();
    BigDecimal quantity = returned.quantity();
    if (!originals.stream().allMatch(Item::calculated)
        || soldQuantity.signum() <= 0
        || quantity == null
        || quantity.signum() <= 0) {
      return Optional.of(Item.activityOnly(number, first.activity(), first.classTrib()));
    }
    BigDecimal share = quantity.min(soldQuantity);
    BigDecimal ibs = prorate(originals, Item::ibsValue, share, soldQuantity);
    BigDecimal cbs = prorate(originals, Item::cbsValue, share, soldQuantity);
    return Optional.of(
        new Item(
            number,
            first.activity(),
            first.classTrib(),
            returned.net(),
            first.ibsRate(),
            ibs,
            first.cbsRate(),
            cbs));
  }

  private static BigDecimal prorate(
      List<Item> originals,
      Function<Item, BigDecimal> value,
      BigDecimal share,
      BigDecimal soldQuantity) {
    BigDecimal total = originals.stream().map(value).reduce(BigDecimal.ZERO, BigDecimal::add);
    return total.multiply(share).divide(soldQuantity, 2, RoundingMode.HALF_UP);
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
