package com.binitech.fiscal.application.ports.inbound;

import com.binitech.fiscal.domain.Address;
import com.binitech.fiscal.domain.Issuer;
import com.binitech.fiscal.domain.SefazOutcome;
import com.binitech.fiscal.domain.TaxRegime;
import java.math.BigDecimal;
import java.util.Optional;

public interface IssuerUseCase {

  Optional<Issuer> find(String tenantId);

  Issuer save(String tenantId, IssuerCommand command);

  Issuer uploadCertificate(String tenantId, byte[] pfx, String password);

  SefazOutcome sefazStatus(String tenantId);

  Issuer saveSimples(String tenantId, SimplesCommand command);

  record SimplesCommand(
      String activity,
      String classTrib,
      BigDecimal ibsRate,
      BigDecimal cbsRate,
      String ratesPeriod) {}

  record IssuerCommand(
      String cnpj,
      String razaoSocial,
      String nomeFantasia,
      String inscricaoEstadual,
      TaxRegime regime,
      Address address,
      String telefone,
      String email,
      Integer serie,
      Integer nfeSerie,
      String defaultNcm,
      String defaultCfop,
      String defaultCsosn,
      boolean autoIssue,
      boolean contingencyEnabled,
      String footerMessage,
      boolean showOperator) {}
}
