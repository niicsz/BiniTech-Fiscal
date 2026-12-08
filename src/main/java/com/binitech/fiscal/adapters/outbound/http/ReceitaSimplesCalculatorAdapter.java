package com.binitech.fiscal.adapters.outbound.http;

import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorUnavailableException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public class ReceitaSimplesCalculatorAdapter implements SimplesCalculatorPort {

  private static final String VERSION = "1.0.0";
  private static final String NFCE = "65";
  private static final Pattern ERROR_CODE = Pattern.compile("^[A-Z]{2,4}-\\d{3}$");

  private final RestClient client;

  public ReceitaSimplesCalculatorAdapter(RestClient client) {
    this.client = client;
  }

  @Override
  public Result calculate(Request request) {
    OperationBody body =
        new OperationBody(
            request.operationId(),
            VERSION,
            request.date().toString(),
            NFCE,
            request.crt(),
            request.items().stream().map(ReceitaSimplesCalculatorAdapter::item).toList());
    try {
      ResponseBody response =
          client
              .post()
              .uri("/calculadora/{modo}/simples-nacional", "observabilidade")
              .contentType(MediaType.APPLICATION_JSON)
              .body(body)
              .retrieve()
              .body(ResponseBody.class);
      if (response == null || response.objetos() == null) {
        throw new SimplesCalculatorUnavailableException(
            "A calculadora do Simples respondeu sem itens.", null);
      }
      return new Result(
          response.objetos().stream().map(ReceitaSimplesCalculatorAdapter::result).toList());
    } catch (RestClientException e) {
      throw new SimplesCalculatorUnavailableException("A calculadora do Simples não respondeu.", e);
    }
  }

  private static ItemBody item(RequestItem item) {
    return new ItemBody(
        item.number(),
        item.activity(),
        item.classTrib(),
        item.ncm(),
        plain(item.base()),
        "0.00",
        plain(item.ibsRate()),
        plain(item.cbsRate()));
  }

  private static ResultItem result(ObjectBody object) {
    TribBody trib = object.tribCalc();
    List<String> errors =
        object.erros() == null
            ? List.of()
            : object.erros().stream().map(ReceitaSimplesCalculatorAdapter::errorCode).toList();
    return new ResultItem(
        object.nObj() == null ? 0 : object.nObj(),
        object.estadoItem(),
        trib == null ? null : trib.vBC(),
        trib == null ? null : trib.pIBSSN(),
        trib == null ? null : trib.vIBSSN(),
        trib == null ? null : trib.pCBSSN(),
        trib == null ? null : trib.vCBSSN(),
        errors);
  }

  private static String errorCode(ErrorBody error) {
    String code = error.code();
    return code != null && ERROR_CODE.matcher(code).matches() ? code : "erro não identificado";
  }

  private static String plain(BigDecimal value) {
    return value == null ? null : value.toPlainString();
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record OperationBody(
      String id,
      String versao,
      String data,
      String tpDoc,
      @JsonProperty("CRT") String crt,
      List<ItemBody> itens) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record ItemBody(
      Integer numero,
      @JsonProperty("cAtivSN") String cAtivSN,
      @JsonProperty("cClassTrib") String cClassTrib,
      String ncm,
      String baseCalculo,
      String valorImpostoSeletivo,
      @JsonProperty("pIBSSN") String pIBSSN,
      @JsonProperty("pCBSSN") String pCBSSN) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ResponseBody(List<ObjectBody> objetos) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ObjectBody(
      @JsonProperty("nObj") Integer nObj,
      String estadoItem,
      TribBody tribCalc,
      List<ErrorBody> erros) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record TribBody(
      @JsonProperty("vBC") BigDecimal vBC,
      @JsonProperty("pIBSSN") BigDecimal pIBSSN,
      @JsonProperty("vIBSSN") BigDecimal vIBSSN,
      @JsonProperty("pCBSSN") BigDecimal pCBSSN,
      @JsonProperty("vCBSSN") BigDecimal vCBSSN) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ErrorBody(String code, String detail) {}
}
