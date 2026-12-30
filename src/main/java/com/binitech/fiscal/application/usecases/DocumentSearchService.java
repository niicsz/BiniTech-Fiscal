package com.binitech.fiscal.application.usecases;

import com.binitech.fiscal.application.ports.inbound.DocumentSearchUseCase;
import com.binitech.fiscal.application.ports.outbound.DocumentSearchPort;
import com.binitech.fiscal.domain.DocumentFilter;
import com.binitech.fiscal.domain.DocumentPage;
import com.binitech.fiscal.domain.FiscalDocument;
import com.binitech.fiscal.domain.FiscalStatus;
import com.binitech.fiscal.domain.ReturnDocument;
import com.binitech.fiscal.domain.ReturnStatus;
import com.binitech.fiscal.domain.exception.BusinessException;
import java.time.ZoneId;

public class DocumentSearchService implements DocumentSearchUseCase {

  static final int PAGE_SIZE = 50;
  private static final int MAX_DAYS = 366;
  private static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");

  private final DocumentSearchPort documents;

  public DocumentSearchService(DocumentSearchPort documents) {
    this.documents = documents;
  }

  @Override
  public DocumentPage<FiscalDocument> nfce(
      String tenantId, Period period, FiscalStatus status, Integer numero, int page) {
    return documents.nfce(filter(tenantId, period, status, numero, page));
  }

  @Override
  public DocumentPage<ReturnDocument> returns(
      String tenantId, Period period, ReturnStatus status, Integer numero, int page) {
    return documents.returns(filter(tenantId, period, status, numero, page));
  }

  private static <S extends Enum<S>> DocumentFilter<S> filter(
      String tenantId, Period period, S status, Integer numero, int page) {
    if (period.end().isBefore(period.start())) {
      throw new BusinessException("A data final precisa ser igual ou depois da inicial.");
    }
    if (period.start().plusDays(MAX_DAYS).isBefore(period.end())) {
      throw new BusinessException("Escolha um período de até um ano.");
    }
    return new DocumentFilter<>(
        tenantId,
        period.start().atStartOfDay(BRASILIA).toInstant(),
        period.end().plusDays(1).atStartOfDay(BRASILIA).toInstant(),
        status,
        numero,
        page,
        PAGE_SIZE);
  }
}
