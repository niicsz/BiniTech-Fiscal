package com.binitech.fiscal.adapters.inbound.web;

import com.binitech.fiscal.adapters.inbound.web.generated.api.DocumentsApi;
import com.binitech.fiscal.adapters.inbound.web.generated.model.NfcePageDTO;
import com.binitech.fiscal.adapters.inbound.web.generated.model.NfceStatus;
import com.binitech.fiscal.adapters.inbound.web.generated.model.ReturnPageDTO;
import com.binitech.fiscal.adapters.inbound.web.generated.model.ReturnStatus;
import com.binitech.fiscal.application.ports.inbound.DocumentSearchUseCase;
import com.binitech.fiscal.application.ports.inbound.DocumentSearchUseCase.Period;
import com.binitech.fiscal.domain.FiscalStatus;
import java.time.LocalDate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DocumentsController implements DocumentsApi {

  private final DocumentSearchUseCase documents;

  public DocumentsController(DocumentSearchUseCase documents) {
    this.documents = documents;
  }

  @Override
  public ResponseEntity<NfcePageDTO> searchNfce(
      LocalDate start, LocalDate end, NfceStatus status, Integer numero, Integer page) {
    var result =
        documents.nfce(
            CurrentSession.storeAdmin().tenantId(),
            new Period(start, end),
            status == null ? null : FiscalStatus.valueOf(status.name()),
            numero,
            page);
    return ResponseEntity.ok(
        new NfcePageDTO()
            .items(result.items().stream().map(WebMapper::nfce).toList())
            .total(result.total())
            .page(result.page())
            .size(result.size()));
  }

  @Override
  public ResponseEntity<ReturnPageDTO> searchReturns(
      LocalDate start, LocalDate end, ReturnStatus status, Integer numero, Integer page) {
    var result =
        documents.returns(
            CurrentSession.storeAdmin().tenantId(),
            new Period(start, end),
            status == null ? null : com.binitech.fiscal.domain.ReturnStatus.valueOf(status.name()),
            numero,
            page);
    return ResponseEntity.ok(
        new ReturnPageDTO()
            .items(result.items().stream().map(WebMapper::returnDocument).toList())
            .total(result.total())
            .page(result.page())
            .size(result.size()));
  }
}
