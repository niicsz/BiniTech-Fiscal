package com.binitech.fiscal.application.usecases;

import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort.RequestItem;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort.Result;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort.ResultItem;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorUnavailableException;
import com.binitech.fiscal.domain.FiscalDocument;
import com.binitech.fiscal.domain.Issuer;
import com.binitech.fiscal.domain.SaleSnapshot;
import com.binitech.fiscal.domain.SimplesTaxation;
import com.binitech.fiscal.domain.TaxRegime;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SimplesTaxationService {

  public static final String DEFAULT_ACTIVITY = "01";
  public static final String DEFAULT_CLASS_TRIB = "000001";
  static final String MISSING_RATES =
      "Nota sem o IBS e a CBS do Simples: informe as alíquotas efetivas do mês (PGDAS-D) nos"
          + " dados fiscais.";
  static final String CALCULATOR_DOWN =
      "Nota sem o IBS e a CBS do Simples: a calculadora da Receita não respondeu.";

  private static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");
  private static final BigDecimal MAX_RATE = BigDecimal.valueOf(100);
  private static final int MAX_REASONS = 5;
  private static final Set<String> KNOWN_STATES =
      Set.of(
          "CALCULADO",
          "NAO_CALCULADO",
          "NAO_IMPLEMENTADO",
          "INCONSISTENCIA_ENTRADA",
          "CALCULO_SIMULADO",
          "FALHA_TECNICA");
  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final BigDecimal TOLERANCE = new BigDecimal("0.01");
  private static final Pattern ACTIVITY = Pattern.compile("^(01|02|03|04|90)$");
  private static final Pattern CLASS_TRIB = Pattern.compile("^\\d{6}$");
  private static final Pattern ERROR_CODE = Pattern.compile("^[A-Z]{2,4}-\\d{3}$");
  private static final Logger log = LoggerFactory.getLogger(SimplesTaxationService.class);

  private final SimplesCalculatorPort calculator;
  private final LocalDate start;

  public SimplesTaxationService(SimplesCalculatorPort calculator, LocalDate start) {
    this.calculator = calculator;
    this.start = start;
  }

  public Outcome taxationFor(Issuer issuer, FiscalDocument document) {
    if (issuer.getRegime() != TaxRegime.SIMPLES_NACIONAL || document.getIssuedAt() == null) {
      return Outcome.NONE;
    }
    LocalDate date = LocalDate.ofInstant(document.getIssuedAt(), BRASILIA);
    if (date.isBefore(start)) {
      return Outcome.NONE;
    }
    List<SaleSnapshot.Item> items = document.getSale().items();
    SimplesTaxation previous = document.getSimplesTaxation();
    if (previous != null
        && date.equals(previous.date())
        && previous.fullyCalculated(items.size())) {
      return new Outcome(previous, null);
    }
    String storeActivity = valid(issuer.getSimplesActivity(), ACTIVITY, DEFAULT_ACTIVITY);
    String storeClassTrib = valid(issuer.getSimplesClassTrib(), CLASS_TRIB, DEFAULT_CLASS_TRIB);
    List<Codes> codes =
        items.stream()
            .map(
                item ->
                    new Codes(
                        valid(item.simplesActivity(), ACTIVITY, storeActivity),
                        valid(item.classTrib(), CLASS_TRIB, storeClassTrib)))
            .toList();
    if (issuer.getSimplesIbsRate() == null || issuer.getSimplesCbsRate() == null) {
      return new Outcome(activityOnly(date, codes), MISSING_RATES);
    }
    List<RequestItem> request = new ArrayList<>();
    for (int i = 0; i < items.size(); i++) {
      SaleSnapshot.Item item = items.get(i);
      request.add(
          new RequestItem(
              i + 1,
              codes.get(i).activity(),
              codes.get(i).classTrib(),
              orDefault(item.ncm(), issuer.getDefaultNcm()),
              item.net(),
              issuer.getSimplesIbsRate(),
              issuer.getSimplesCbsRate()));
    }
    Result result;
    try {
      result =
          calculator.calculate(
              new SimplesCalculatorPort.Request(
                  document.getSaleId(), date, issuer.getRegime().crt(), request));
    } catch (SimplesCalculatorUnavailableException e) {
      log.warn(
          "Calculadora do Simples indisponível: tenantId={} saleId={} erro={}",
          document.getTenantId(),
          document.getSaleId(),
          e.getMessage());
      return new Outcome(activityOnly(date, codes), CALCULATOR_DOWN);
    }
    return outcome(date, codes, result);
  }

  private static Outcome outcome(LocalDate date, List<Codes> codes, Result result) {
    Map<Integer, ResultItem> byNumber =
        result.items().stream()
            .collect(Collectors.toMap(ResultItem::number, Function.identity(), (a, b) -> a));
    List<SimplesTaxation.Item> taxed = new ArrayList<>();
    int missing = 0;
    Set<String> reasons = new LinkedHashSet<>();
    for (int number = 1; number <= codes.size(); number++) {
      ResultItem item = byNumber.get(number);
      Codes code = codes.get(number - 1);
      if (item != null && item.calculated() && complete(item)) {
        taxed.add(
            new SimplesTaxation.Item(
                number,
                code.activity(),
                code.classTrib(),
                item.base(),
                item.ibsRate(),
                item.ibsValue(),
                item.cbsRate(),
                item.cbsValue()));
      } else {
        missing++;
        taxed.add(SimplesTaxation.Item.activityOnly(number, code.activity(), code.classTrib()));
        reasons.add(item == null ? "sem resposta" : reason(item));
      }
    }
    return new Outcome(new SimplesTaxation(date, taxed), warning(missing, reasons));
  }

  private static String warning(int missing, Set<String> reasons) {
    if (missing == 0) {
      return null;
    }
    String items = missing == 1 ? " item: " : " itens: ";
    String shown = reasons.stream().limit(MAX_REASONS).collect(Collectors.joining("; "));
    String more = reasons.size() > MAX_REASONS ? "; …" : "";
    return "IBS e CBS do Simples não calculados em " + missing + items + shown + more;
  }

  private static boolean complete(ResultItem item) {
    return amount(item.base())
        && amount(item.ibsValue())
        && amount(item.cbsValue())
        && rate(item.ibsRate())
        && rate(item.cbsRate())
        && matches(item.base(), item.ibsRate(), item.ibsValue())
        && matches(item.base(), item.cbsRate(), item.cbsValue());
  }

  private static boolean matches(BigDecimal base, BigDecimal rate, BigDecimal value) {
    BigDecimal expected = base.multiply(rate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    return expected.subtract(value).abs().compareTo(TOLERANCE) <= 0;
  }

  private static boolean amount(BigDecimal value) {
    return value != null && value.signum() >= 0;
  }

  private static boolean rate(BigDecimal value) {
    return amount(value) && value.compareTo(MAX_RATE) <= 0;
  }

  private static String reason(ResultItem item) {
    if (item.errors() != null && !item.errors().isEmpty()) {
      String code = item.errors().getFirst();
      return code != null && ERROR_CODE.matcher(code).matches() ? code : "erro não identificado";
    }
    return KNOWN_STATES.contains(item.state()) ? item.state() : "estado desconhecido";
  }

  private static SimplesTaxation activityOnly(LocalDate date, List<Codes> codes) {
    List<SimplesTaxation.Item> items = new ArrayList<>();
    for (int number = 1; number <= codes.size(); number++) {
      Codes code = codes.get(number - 1);
      items.add(SimplesTaxation.Item.activityOnly(number, code.activity(), code.classTrib()));
    }
    return new SimplesTaxation(date, items);
  }

  private static String valid(String value, Pattern pattern, String fallback) {
    return value != null && pattern.matcher(value.strip()).matches() ? value.strip() : fallback;
  }

  private static String orDefault(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }

  private record Codes(String activity, String classTrib) {}

  public record Outcome(SimplesTaxation taxation, String warning) {
    static final Outcome NONE = new Outcome(null, null);
  }
}
