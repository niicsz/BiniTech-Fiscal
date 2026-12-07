package com.binitech.fiscal.adapters.inbound.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.binitech.fiscal.adapters.inbound.messaging.SaleCompletedListener.SaleCompletedMessage;
import com.binitech.fiscal.domain.SaleSnapshot;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

class SaleCompletedListenerTest {

  private final JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter();

  private SaleSnapshot read(String json) {
    MessageProperties properties = new MessageProperties();
    properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
    properties.setInferredArgumentType(SaleCompletedMessage.class);
    Object converted =
        converter.fromMessage(new Message(json.getBytes(StandardCharsets.UTF_8), properties));
    return ((SaleCompletedMessage) converted).toSnapshot();
  }

  @Test
  @DisplayName(
      "Lê o cClassTrib e o cAtivSN do produto e ignora campos que o fiscal ainda não conhece")
  void readsProductCodes() {
    SaleSnapshot sale =
        read(
            """
            {
              "tenantId": "t1",
              "saleId": "s1",
              "occurredAt": "2027-01-05T13:00:00Z",
              "items": [
                {
                  "productId": "p1",
                  "description": "Arroz",
                  "ncm": "10063021",
                  "quantity": 1,
                  "unitPrice": 27.90,
                  "total": 27.90,
                  "classTrib": "200003",
                  "simplesActivity": "02",
                  "campoNovo": "x"
                }
              ],
              "payments": [{ "method": "PIX", "amount": 27.90 }]
            }
            """);

    assertThat(sale.items().getFirst().classTrib()).isEqualTo("200003");
    assertThat(sale.items().getFirst().simplesActivity()).isEqualTo("02");
    assertThat(sale.items().getFirst().ncm()).isEqualTo("10063021");
  }

  @Test
  @DisplayName("Evento do PDV antigo, sem os códigos do Simples, continua válido")
  void readsOldEvent() {
    SaleSnapshot sale =
        read(
            """
            {
              "tenantId": "t1",
              "saleId": "s1",
              "items": [{ "productId": "p1", "description": "Arroz", "quantity": 1, "total": 27.90 }]
            }
            """);

    assertThat(sale.items().getFirst().classTrib()).isNull();
    assertThat(sale.items().getFirst().simplesActivity()).isNull();
    assertThat(sale.payments()).isEmpty();
  }
}
