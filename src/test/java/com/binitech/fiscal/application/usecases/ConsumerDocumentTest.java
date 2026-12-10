package com.binitech.fiscal.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.binitech.fiscal.domain.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ConsumerDocumentTest {

  @Test
  @DisplayName("CPF com máscara vira só os 11 dígitos")
  void acceptsCpf() {
    assertThat(NfceService.normalizeConsumerDocument("529.982.247-25")).isEqualTo("52998224725");
  }

  @Test
  @DisplayName("CNPJ numérico com máscara vira os 14 dígitos")
  void acceptsNumericCnpj() {
    assertThat(NfceService.normalizeConsumerDocument("11.222.333/0001-81"))
        .isEqualTo("11222333000181");
  }

  @Test
  @DisplayName("CNPJ alfanumérico do exemplo da Receita é aceito, em maiúsculas")
  void acceptsAlphanumericCnpj() {
    assertThat(NfceService.normalizeConsumerDocument("12.abc.345/01de-35"))
        .isEqualTo("12ABC34501DE35");
    assertThat(IssuerService.validCnpj("12ABC34501DE35")).isTrue();
  }

  @Test
  @DisplayName("Dígito verificador errado é recusado")
  void rejectsWrongCheckDigit() {
    assertThatThrownBy(() -> NfceService.normalizeConsumerDocument("12ABC34501DE36"))
        .isInstanceOf(BusinessException.class)
        .hasMessage("CPF ou CNPJ do consumidor inválido.");
    assertThatThrownBy(() -> NfceService.normalizeConsumerDocument("529.982.247-26"))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("Letras nos dígitos verificadores ou tamanho errado são recusados")
  void rejectsMalformed() {
    assertThatThrownBy(() -> NfceService.normalizeConsumerDocument("12ABC34501DEAB"))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> NfceService.normalizeConsumerDocument("1234567"))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("Vazio ou só pontuação não identifica o consumidor")
  void blankIsNull() {
    assertThat(NfceService.normalizeConsumerDocument(null)).isNull();
    assertThat(NfceService.normalizeConsumerDocument(" ./- ")).isNull();
  }
}
