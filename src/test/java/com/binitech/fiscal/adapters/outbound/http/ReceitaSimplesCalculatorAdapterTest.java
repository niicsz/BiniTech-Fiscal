package com.binitech.fiscal.adapters.outbound.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort.Request;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort.RequestItem;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorPort.Result;
import com.binitech.fiscal.application.ports.outbound.SimplesCalculatorUnavailableException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ReceitaSimplesCalculatorAdapterTest {

  private static final String URL = "http://calculadora-simples:8082/api";
  private static final String ENDPOINT = URL + "/calculadora/observabilidade/simples-nacional";

  private MockRestServiceServer server;
  private ReceitaSimplesCalculatorAdapter adapter;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder().baseUrl(URL);
    server = MockRestServiceServer.bindTo(builder).build();
    adapter = new ReceitaSimplesCalculatorAdapter(builder.build());
  }

  private static Request request() {
    return new Request(
        "sale-1",
        LocalDate.of(2027, 3, 15),
        "1",
        List.of(
            new RequestItem(
                1,
                "01",
                "000001",
                "22021000",
                new BigDecimal("950.00"),
                new BigDecimal("1.25"),
                new BigDecimal("2.75"))));
  }

  @Test
  @DisplayName("Manda a operação no leiaute da calculadora e lê o estado e os valores do item")
  void calculates() {
    server
        .expect(requestTo(ENDPOINT))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.id").value("sale-1"))
        .andExpect(jsonPath("$.data").value("2027-03-15"))
        .andExpect(jsonPath("$.tpDoc").value("65"))
        .andExpect(jsonPath("$.CRT").value("1"))
        .andExpect(jsonPath("$.itens[0].numero").value(1))
        .andExpect(jsonPath("$.itens[0].cAtivSN").value("01"))
        .andExpect(jsonPath("$.itens[0].cClassTrib").value("000001"))
        .andExpect(jsonPath("$.itens[0].ncm").value("22021000"))
        .andExpect(jsonPath("$.itens[0].baseCalculo").value("950.00"))
        .andExpect(jsonPath("$.itens[0].valorImpostoSeletivo").value("0.00"))
        .andExpect(jsonPath("$.itens[0].pIBSSN").value("1.25"))
        .andExpect(jsonPath("$.itens[0].pCBSSN").value("2.75"))
        .andRespond(
            withSuccess(
                """
                {
                  "objetos": [
                    {
                      "nObj": 1,
                      "estadoItem": "CALCULADO",
                      "tribCalc": {
                        "vRBSNitem": "950.00",
                        "tpRBSN": 1,
                        "vBC": "950.00",
                        "pIBSSN": "1.25",
                        "vIBSSN": "11.88",
                        "pCBSSN": "2.75",
                        "vCBSSN": "26.12"
                      }
                    }
                  ],
                  "total": { "vBC": "950.00", "vIBSSNtot": "11.88", "vCBSSNtot": "26.12" }
                }
                """,
                MediaType.APPLICATION_JSON));

    Result result = adapter.calculate(request());

    server.verify();
    assertThat(result.items()).hasSize(1);
    assertThat(result.items().getFirst().calculated()).isTrue();
    assertThat(result.items().getFirst().number()).isEqualTo(1);
    assertThat(result.items().getFirst().ibsValue()).isEqualByComparingTo("11.88");
    assertThat(result.items().getFirst().cbsValue()).isEqualByComparingTo("26.12");
    assertThat(result.items().getFirst().base()).isEqualByComparingTo("950.00");
  }

  @Test
  @DisplayName("Erros por item chegam com o código VSN")
  void readsItemErrors() {
    server
        .expect(requestTo(ENDPOINT))
        .andRespond(
            withSuccess(
                """
                {
                  "objetos": [
                    {
                      "nObj": 1,
                      "estadoItem": "INCONSISTENCIA_ENTRADA",
                      "erros": [
                        { "code": "VSN-021", "title": "cClassTrib", "detail": "fora de vigência" }
                      ]
                    }
                  ]
                }
                """,
                MediaType.APPLICATION_JSON));

    Result result = adapter.calculate(request());

    assertThat(result.items().getFirst().calculated()).isFalse();
    assertThat(result.items().getFirst().errors()).containsExactly("VSN-021");
  }

  @Test
  @DisplayName("Falha HTTP vira calculadora indisponível")
  void serverError() {
    server.expect(requestTo(ENDPOINT)).andRespond(withServerError());

    Request request = request();

    assertThatThrownBy(() -> adapter.calculate(request))
        .isInstanceOf(SimplesCalculatorUnavailableException.class);
  }
}
