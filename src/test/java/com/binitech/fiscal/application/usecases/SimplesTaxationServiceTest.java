package com.binitech.fiscal.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort.Request;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort.Result;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort.ResultItem;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorUnavailableException;
import com.binitech.fiscal.domain.FiscalDocument;
import com.binitech.fiscal.domain.Issuer;
import com.binitech.fiscal.domain.SaleSnapshot;
import com.binitech.fiscal.domain.SimplesTaxation;
import com.binitech.fiscal.domain.TaxRegime;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SimplesTaxationServiceTest {

  private static final LocalDate START = LocalDate.of(2027, 1, 1);
  private static final Instant JANUARY = Instant.parse("2027-01-05T13:00:00Z");

  private final List<Request> requests = new ArrayList<>();

  private SimplesTaxationService service(Function<Request, Result> answer) {
    SimplesCalculatorPort calculator =
        request -> {
          requests.add(request);
          return answer.apply(request);
        };
    return new SimplesTaxationService(calculator, START);
  }

  private static Issuer issuer(TaxRegime regime, String ibsRate, String cbsRate) {
    Issuer issuer = new Issuer();
    issuer.setTenantId("t1");
    issuer.setRegime(regime);
    issuer.setDefaultNcm("21069090");
    issuer.setSimplesIbsRate(ibsRate == null ? null : new BigDecimal(ibsRate));
    issuer.setSimplesCbsRate(cbsRate == null ? null : new BigDecimal(cbsRate));
    return issuer;
  }

  private static FiscalDocument document(Instant issuedAt) {
    SaleSnapshot sale =
        new SaleSnapshot(
            "t1",
            "sale-1",
            issuedAt,
            null,
            null,
            List.of(
                new SaleSnapshot.Item(
                    "p1",
                    "Refrigerante",
                    null,
                    "22021000",
                    null,
                    null,
                    "UN",
                    new BigDecimal("2"),
                    new BigDecimal("5.50"),
                    new BigDecimal("11.00"),
                    new BigDecimal("1.00"),
                    null),
                new SaleSnapshot.Item(
                    "p2",
                    "Pão",
                    null,
                    null,
                    null,
                    null,
                    "KG",
                    new BigDecimal("1"),
                    new BigDecimal("9.00"),
                    new BigDecimal("9.00"),
                    null,
                    null)),
            List.of());
    FiscalDocument document = new FiscalDocument();
    document.setTenantId("t1");
    document.setSaleId("sale-1");
    document.setSale(sale);
    document.setIssuedAt(issuedAt);
    return document;
  }

  private static ResultItem calculated(int number, String base, String ibs, String cbs) {
    return new ResultItem(
        number,
        "CALCULADO",
        new BigDecimal(base),
        new BigDecimal("1.25"),
        new BigDecimal(ibs),
        new BigDecimal("2.75"),
        new BigDecimal(cbs),
        List.of());
  }

  @Test
  @DisplayName("Loja MEI e nota antes de 2027 não chamam a calculadora")
  void outsideScope() {
    SimplesTaxationService service = service(request -> null);

    assertThat(
            service
                .taxationFor(issuer(TaxRegime.MEI, "1.25", "2.75"), document(JANUARY))
                .taxation())
        .isNull();
    assertThat(
            service
                .taxationFor(
                    issuer(TaxRegime.SIMPLES_NACIONAL, "1.25", "2.75"),
                    document(Instant.parse("2026-12-31T23:00:00Z")))
                .taxation())
        .isNull();
    assertThat(requests).isEmpty();
  }

  @Test
  @DisplayName("Sem alíquotas efetivas a nota leva só o cAtivSN e um aviso")
  void missingRates() {
    SimplesTaxationService.Outcome outcome =
        service(request -> null)
            .taxationFor(issuer(TaxRegime.SIMPLES_NACIONAL, null, null), document(JANUARY));

    assertThat(outcome.taxation().items())
        .extracting(SimplesTaxation.Item::activity)
        .containsExactly("01", "01");
    assertThat(outcome.taxation().hasCalculatedItems()).isFalse();
    assertThat(outcome.warning()).isEqualTo(SimplesTaxationService.MISSING_RATES);
    assertThat(requests).isEmpty();
  }

  @Test
  @DisplayName("Manda base líquida, NCM, CRT e alíquotas e guarda os valores calculados")
  void calculatesItems() {
    SimplesTaxationService.Outcome outcome =
        service(
                request ->
                    new Result(
                        List.of(
                            calculated(1, "10.00", "0.13", "0.28"),
                            calculated(2, "9.00", "0.11", "0.25"))))
            .taxationFor(issuer(TaxRegime.SIMPLES_NACIONAL, "1.25", "2.75"), document(JANUARY));

    Request request = requests.getFirst();
    assertThat(request.crt()).isEqualTo("1");
    assertThat(request.date()).isEqualTo(LocalDate.of(2027, 1, 5));
    assertThat(request.items().get(0).base()).isEqualByComparingTo("10.00");
    assertThat(request.items().get(0).ncm()).isEqualTo("22021000");
    assertThat(request.items().get(1).ncm()).isEqualTo("21069090");
    assertThat(request.items().get(1).classTrib()).isEqualTo("000001");
    assertThat(request.items().get(1).ibsRate()).isEqualByComparingTo("1.25");
    assertThat(outcome.warning()).isNull();
    assertThat(outcome.taxation().baseTotal()).isEqualByComparingTo("19.00");
    assertThat(outcome.taxation().ibsTotal()).isEqualByComparingTo("0.24");
    assertThat(outcome.taxation().cbsTotal()).isEqualByComparingTo("0.53");
    assertThat(outcome.taxation().item(2).orElseThrow().cst()).isEqualTo("000");
  }

  @Test
  @DisplayName(
      "cClassTrib e cAtivSN do produto valem no lugar do padrão da loja; código inválido cai no padrão")
  void productCodes() {
    FiscalDocument document = document(JANUARY);
    List<SaleSnapshot.Item> items =
        document.getSale().items().stream()
            .map(
                item ->
                    new SaleSnapshot.Item(
                        item.code(),
                        item.description(),
                        item.barcode(),
                        item.ncm(),
                        item.cfop(),
                        item.csosn(),
                        item.unit(),
                        item.quantity(),
                        item.unitPrice(),
                        item.total(),
                        item.discount(),
                        item.surcharge(),
                        "p1".equals(item.code()) ? "200003" : "20003",
                        "p1".equals(item.code()) ? "02" : "05"))
            .toList();
    SaleSnapshot sale = document.getSale();
    document.setSale(
        new SaleSnapshot(
            sale.tenantId(),
            sale.saleId(),
            sale.occurredAt(),
            sale.consumerCpf(),
            sale.consumerName(),
            items,
            sale.payments()));
    Issuer issuer = issuer(TaxRegime.SIMPLES_NACIONAL, "1.25", "2.75");
    issuer.setSimplesActivity("01");
    issuer.setSimplesClassTrib("000001");

    SimplesTaxationService.Outcome outcome =
        service(
                request ->
                    new Result(
                        List.of(
                            calculated(1, "10.00", "0.13", "0.28"),
                            calculated(2, "9.00", "0.11", "0.25"))))
            .taxationFor(issuer, document);

    Request sent = requests.getFirst();
    assertThat(sent.items().get(0).classTrib()).isEqualTo("200003");
    assertThat(sent.items().get(0).activity()).isEqualTo("02");
    assertThat(sent.items().get(1).classTrib()).isEqualTo("000001");
    assertThat(sent.items().get(1).activity()).isEqualTo("01");
    assertThat(outcome.taxation().item(1).orElseThrow().cst()).isEqualTo("200");
    assertThat(outcome.taxation().item(1).orElseThrow().activity()).isEqualTo("02");
    assertThat(outcome.taxation().item(2).orElseThrow().classTrib()).isEqualTo("000001");

    SimplesTaxationService.Outcome withoutRates =
        service(request -> null)
            .taxationFor(issuer(TaxRegime.SIMPLES_NACIONAL, null, null), document);
    assertThat(withoutRates.taxation().items())
        .extracting(SimplesTaxation.Item::activity)
        .containsExactly("02", "01");
  }

  @Test
  @DisplayName("Padrão da loja inválido cai no 01 e no 000001")
  void invalidStoreDefaults() {
    Issuer issuer = issuer(TaxRegime.SIMPLES_NACIONAL, "1.25", "2.75");
    issuer.setSimplesActivity("05");
    issuer.setSimplesClassTrib("12");

    SimplesTaxationService.Outcome outcome =
        service(
                request ->
                    new Result(
                        List.of(
                            calculated(1, "10.00", "0.13", "0.28"),
                            calculated(2, "9.00", "0.11", "0.25"))))
            .taxationFor(issuer, document(JANUARY));

    Request sent = requests.getFirst();
    assertThat(sent.items())
        .extracting(SimplesCalculatorPort.RequestItem::activity)
        .containsExactly("01", "01");
    assertThat(sent.items())
        .extracting(SimplesCalculatorPort.RequestItem::classTrib)
        .containsExactly("000001", "000001");
    assertThat(outcome.taxation().item(1).orElseThrow().cst()).isEqualTo("000");
    assertThat(outcome.taxation().hasCalculatedItems()).isTrue();
  }

  @Test
  @DisplayName("Item recusado pela calculadora sai sem gTribSN e o motivo vai para o aviso")
  void partialCalculation() {
    SimplesTaxationService.Outcome outcome =
        service(
                request ->
                    new Result(
                        List.of(
                            calculated(1, "10.00", "0.13", "0.28"),
                            new ResultItem(
                                2,
                                "INCONSISTENCIA_ENTRADA",
                                null,
                                null,
                                null,
                                null,
                                null,
                                List.of("VSN-021")))))
            .taxationFor(issuer(TaxRegime.SIMPLES_NACIONAL, "1.25", "2.75"), document(JANUARY));

    assertThat(outcome.taxation().item(1).orElseThrow().calculated()).isTrue();
    assertThat(outcome.taxation().item(2).orElseThrow().calculated()).isFalse();
    assertThat(outcome.taxation().ibsTotal()).isEqualByComparingTo("0.13");
    assertThat(outcome.warning()).contains("1 item").contains("VSN-021");
  }

  @Test
  @DisplayName("Na remontagem do mesmo dia reaproveita o cálculo completo sem chamar a calculadora")
  void reusesCompleteCalculation() {
    SimplesTaxationService service =
        service(
            request ->
                new Result(
                    List.of(
                        calculated(1, "10.00", "0.13", "0.28"),
                        calculated(2, "9.00", "0.11", "0.25"))));
    Issuer issuer = issuer(TaxRegime.SIMPLES_NACIONAL, "1.25", "2.75");
    FiscalDocument document = document(JANUARY);
    document.setSimplesTaxation(service.taxationFor(issuer, document).taxation());

    document.setIssuedAt(JANUARY.plusSeconds(600));
    SimplesTaxationService.Outcome again = service.taxationFor(issuer, document);

    assertThat(again.taxation()).isSameAs(document.getSimplesTaxation());
    assertThat(requests).hasSize(1);

    document.setIssuedAt(Instant.parse("2027-01-06T13:00:00Z"));
    service.taxationFor(issuer, document);
    assertThat(requests).hasSize(2);
  }

  @Test
  @DisplayName("Estado desconhecido da calculadora não vai cru para o aviso")
  void unknownStateIsNotEchoed() {
    SimplesTaxationService.Outcome outcome =
        service(
                request ->
                    new Result(
                        List.of(
                            calculated(1, "10.00", "0.13", "0.28"),
                            new ResultItem(
                                2, "<script>", null, null, null, null, null, List.of()))))
            .taxationFor(issuer(TaxRegime.SIMPLES_NACIONAL, "1.25", "2.75"), document(JANUARY));

    assertThat(outcome.warning()).contains("estado desconhecido").doesNotContain("<script>");
  }

  @Test
  @DisplayName("Erro fora do formato de código da calculadora não vai cru para o aviso")
  void unknownErrorIsNotEchoed() {
    SimplesTaxationService.Outcome outcome =
        service(
                request ->
                    new Result(
                        List.of(
                            calculated(1, "10.00", "0.13", "0.28"),
                            new ResultItem(
                                2,
                                "INCONSISTENCIA_ENTRADA",
                                null,
                                null,
                                null,
                                null,
                                null,
                                List.of("<img src=x onerror=alert(1)>")))))
            .taxationFor(issuer(TaxRegime.SIMPLES_NACIONAL, "1.25", "2.75"), document(JANUARY));

    assertThat(outcome.warning()).contains("erro não identificado").doesNotContain("<img");
  }

  @Test
  @DisplayName("Valor que não bate com base × alíquota não entra na nota")
  void inconsistentValues() {
    SimplesTaxationService.Outcome outcome =
        service(
                request ->
                    new Result(
                        List.of(
                            calculated(1, "10.00", "0.13", "0.28"),
                            calculated(2, "9.00", "5.00", "0.25"))))
            .taxationFor(issuer(TaxRegime.SIMPLES_NACIONAL, "1.25", "2.75"), document(JANUARY));

    assertThat(outcome.taxation().item(1).orElseThrow().calculated()).isTrue();
    assertThat(outcome.taxation().item(2).orElseThrow().calculated()).isFalse();
    assertThat(outcome.warning()).contains("1 item");
  }

  @Test
  @DisplayName("Calculadora fora do ar não segura a nota: sai só com o cAtivSN e um aviso")
  void calculatorDown() {
    SimplesTaxationService.Outcome outcome =
        service(
                request -> {
                  throw new SimplesCalculatorUnavailableException("timeout", null);
                })
            .taxationFor(issuer(TaxRegime.SIMPLES_NACIONAL, "1.25", "2.75"), document(JANUARY));

    assertThat(outcome.taxation().items()).hasSize(2);
    assertThat(outcome.taxation().hasCalculatedItems()).isFalse();
    assertThat(outcome.warning()).isEqualTo(SimplesTaxationService.CALCULATOR_DOWN);
  }
}
