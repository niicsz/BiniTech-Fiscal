package com.binitech.fiscal.application.ports.inbound;

import com.binitech.fiscal.domain.DocumentPage;
import com.binitech.fiscal.domain.FiscalDocument;
import com.binitech.fiscal.domain.FiscalStatus;
import com.binitech.fiscal.domain.ReturnDocument;
import com.binitech.fiscal.domain.ReturnStatus;
import java.time.LocalDate;

public interface DocumentSearchUseCase {

  DocumentPage<FiscalDocument> nfce(
      String tenantId, Period period, FiscalStatus status, Integer numero, int page);

  DocumentPage<ReturnDocument> returns(
      String tenantId, Period period, ReturnStatus status, Integer numero, int page);

  record Period(LocalDate start, LocalDate end) {}
}
