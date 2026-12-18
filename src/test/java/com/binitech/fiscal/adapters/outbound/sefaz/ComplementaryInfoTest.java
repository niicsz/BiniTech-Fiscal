package com.binitech.fiscal.adapters.outbound.sefaz;

import static org.assertj.core.api.Assertions.assertThat;

import com.binitech.fiscal.domain.Issuer;
import com.binitech.fiscal.domain.SaleSnapshot;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ComplementaryInfoTest {

  private static final LocalDateTime AT = LocalDateTime.of(2026, 12, 18, 9, 30);

  private static Issuer issuer(String fantasia, String footer, boolean showOperator) {
    Issuer issuer = new Issuer();
    issuer.setRazaoSocial("Mercadinho Teste Ltda");
    issuer.setNomeFantasia(fantasia);
    issuer.setFooterMessage(footer);
    issuer.setShowOperator(showOperator);
    return issuer;
  }

  private static SaleSnapshot sale(String operator) {
    return new SaleSnapshot(
        "t1",
        "s1",
        Instant.parse("2026-12-18T12:30:00Z"),
        null,
        null,
        List.of(),
        List.of(),
        operator);
  }

  @Test
  @DisplayName("Sem mensagem e sem operador, a nota não leva informações complementares")
  void nothingWhenNotConfigured() {
    assertThat(NfceXmlBuilder.complementaryInfo(issuer("Loja", null, false), sale("Ana"), AT))
        .isNull();
    assertThat(NfceXmlBuilder.complementaryInfo(issuer("Loja", "   ", true), sale(null), AT))
        .isNull();
    assertThat(NfceXmlBuilder.complementaryInfo(issuer("Loja", "  ", false), sale("Ana"), AT))
        .isNull();
  }

  @Test
  @DisplayName("Troca as variáveis e junta o operador, sem acento nem caractere proibido")
  void replacesVariables() {
    Issuer issuer =
        issuer("Mercadinho São João", "Volte sempre à {loja}! {operador} <{data}>", true);
    assertThat(NfceXmlBuilder.complementaryInfo(issuer, sale(" Ana Lúcia "), AT))
        .isEqualTo(
            "Volte sempre a Mercadinho Sao Joao! Ana Lucia 18/12/2026 | Operador: Ana Lucia");
  }

  @Test
  @DisplayName("Sem nome fantasia usa a razão social, e sem operador a variável fica vazia")
  void fallsBackToLegalName() {
    assertThat(
            NfceXmlBuilder.complementaryInfo(
                issuer(null, "Obrigado, {loja}. Caixa: {operador}", true), sale(null), AT))
        .isEqualTo("Obrigado, Mercadinho Teste Ltda. Caixa:");
    assertThat(NfceXmlBuilder.complementaryInfo(issuer("Loja", null, true), sale("Bia"), AT))
        .isEqualTo("Operador: Bia");
  }

  @Test
  @DisplayName("Corta no limite de 5000 caracteres do campo")
  void cutsAtTheFieldLimit() {
    String info =
        NfceXmlBuilder.complementaryInfo(
            issuer("Loja", "a".repeat(400), true), sale("b".repeat(6000)), AT);
    assertThat(info).hasSize(5000).startsWith("a".repeat(400) + " | Operador: b");
  }
}
