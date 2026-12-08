package com.binitech.fiscal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SimplesTaxationTest {

  private static SaleSnapshot.Item line(String code, String quantity, String total) {
    return new SaleSnapshot.Item(
        code,
        "Produto " + code,
        null,
        "22021000",
        null,
        null,
        "UN",
        new BigDecimal(quantity),
        new BigDecimal(total).divide(new BigDecimal(quantity)),
        new BigDecimal(total),
        null,
        null);
  }

  private static SimplesTaxation.Item calculated(int number, String base, String ibs, String cbs) {
    return new SimplesTaxation.Item(
        number,
        "01",
        "000001",
        new BigDecimal(base),
        new BigDecimal("1.25"),
        new BigDecimal(ibs),
        new BigDecimal("2.75"),
        new BigDecimal(cbs));
  }

  private static final List<SaleSnapshot.Item> SOLD =
      List.of(
          line("p1", "3", "30.00"),
          line("p2", "1", "9.00"),
          line("p1", "1", "10.00"),
          line("p3", "2", "8.00"));

  private static final SimplesTaxation ORIGINAL =
      new SimplesTaxation(
          LocalDate.of(2027, 1, 5),
          List.of(
              calculated(1, "30.00", "0.38", "0.83"),
              calculated(2, "9.00", "0.11", "0.25"),
              calculated(3, "10.00", "0.13", "0.27"),
              SimplesTaxation.Item.activityOnly(4, "02", "200003")));

  @Test
  @DisplayName("Devolução total do item espelha os valores da NFC-e")
  void fullReturnMirrorsValues() {
    SimplesTaxation mirror = ORIGINAL.mirror(SOLD, List.of(line("p2", "1", "9.00")));

    SimplesTaxation.Item item = mirror.item(1).orElseThrow();
    assertThat(mirror.date()).isEqualTo(LocalDate.of(2027, 1, 5));
    assertThat(item.calculated()).isTrue();
    assertThat(item.base()).isEqualByComparingTo("9.00");
    assertThat(item.ibsRate()).isEqualByComparingTo("1.25");
    assertThat(item.ibsValue()).isEqualByComparingTo("0.11");
    assertThat(item.cbsValue()).isEqualByComparingTo("0.25");
    assertThat(item.cst()).isEqualTo("000");
  }

  @Test
  @DisplayName("Devolução parcial soma as linhas do mesmo produto e rateia pela quantidade")
  void partialReturnProrates() {
    SimplesTaxation mirror = ORIGINAL.mirror(SOLD, List.of(line("p1", "2", "20.00")));

    SimplesTaxation.Item item = mirror.item(1).orElseThrow();
    assertThat(item.base()).isEqualByComparingTo("20.00");
    assertThat(item.ibsValue()).isEqualByComparingTo("0.26");
    assertThat(item.cbsValue()).isEqualByComparingTo("0.55");
    assertThat(mirror.ibsTotal()).isEqualByComparingTo("0.26");
  }

  @Test
  @DisplayName(
      "Item sem gTribSN na NFC-e volta só com o cAtivSN e produto fora da venda fica sem grupo")
  void activityOnlyAndUnknown() {
    SimplesTaxation mirror =
        ORIGINAL.mirror(SOLD, List.of(line("p3", "1", "4.00"), line("p9", "1", "1.00")));

    SimplesTaxation.Item item = mirror.item(1).orElseThrow();
    assertThat(item.calculated()).isFalse();
    assertThat(item.activity()).isEqualTo("02");
    assertThat(item.classTrib()).isEqualTo("200003");
    assertThat(mirror.item(2)).isEmpty();
    assertThat(mirror.hasCalculatedItems()).isFalse();
  }

  @Test
  @DisplayName(
      "Item sem vIBSSN ou com cClassTrib curto não conta como calculado e o espelho não quebra")
  void incompleteItemsDoNotBreakMirror() {
    SimplesTaxation.Item withoutIbs =
        new SimplesTaxation.Item(
            1,
            "01",
            "000001",
            new BigDecimal("9.00"),
            new BigDecimal("1.25"),
            null,
            new BigDecimal("2.75"),
            new BigDecimal("0.25"));
    SimplesTaxation.Item shortClassTrib =
        new SimplesTaxation.Item(
            2,
            "01",
            "00",
            new BigDecimal("10.00"),
            new BigDecimal("1.25"),
            new BigDecimal("0.13"),
            new BigDecimal("2.75"),
            new BigDecimal("0.28"));
    SimplesTaxation original =
        new SimplesTaxation(LocalDate.of(2027, 1, 5), List.of(withoutIbs, shortClassTrib));

    assertThat(withoutIbs.calculated()).isFalse();
    assertThat(shortClassTrib.cst()).isNull();
    assertThat(shortClassTrib.calculated()).isFalse();
    assertThat(SimplesTaxation.Item.activityOnly(3, "01", null).cst()).isNull();

    SimplesTaxation mirror =
        original.mirror(
            List.of(line("p2", "1", "9.00"), line("p1", "1", "10.00")),
            List.of(line("p2", "1", "9.00"), line("p1", "1", "10.00")));

    assertThat(mirror.item(1).orElseThrow().calculated()).isFalse();
    assertThat(mirror.item(2).orElseThrow().calculated()).isFalse();
    assertThat(mirror.hasCalculatedItems()).isFalse();
    assertThat(mirror.ibsTotal()).isEqualByComparingTo("0");
  }

  @Test
  @DisplayName("Produto sem código na venda ou na devolução fica sem grupo")
  void itemsWithoutCode() {
    SimplesTaxation original =
        new SimplesTaxation(
            LocalDate.of(2027, 1, 5), List.of(calculated(1, "9.00", "0.11", "0.25")));

    SimplesTaxation mirror =
        original.mirror(List.of(line(null, "1", "9.00")), List.of(line(null, "1", "9.00")));

    assertThat(mirror.items()).isEmpty();
  }

  @Test
  @DisplayName("Quantidade devolvida acima da vendida não passa do valor da NFC-e")
  void capsAtSoldQuantity() {
    SimplesTaxation mirror = ORIGINAL.mirror(SOLD, List.of(line("p2", "2", "18.00")));

    assertThat(mirror.item(1).orElseThrow().ibsValue()).isEqualByComparingTo("0.11");
  }
}
