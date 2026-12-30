package com.binitech.fiscal.adapters.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.binitech.fiscal.domain.DocumentFilter;
import com.binitech.fiscal.domain.FiscalDocument;
import com.binitech.fiscal.domain.FiscalStatus;
import com.binitech.fiscal.domain.ReturnDocument;
import com.binitech.fiscal.domain.ReturnStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.data.mongodb.core.MongoTemplate;

@DataMongoTest
class MongoDocumentSearchTest {

  private static final Instant START = Instant.parse("2026-12-01T03:00:00Z");
  private static final Instant END = Instant.parse("2027-01-01T03:00:00Z");

  @Autowired private MongoTemplate mongo;
  private MongoFiscalDocumentRepository documents;
  private MongoDocumentSearch search;

  @BeforeEach
  void setUp() {
    mongo.getDb().drop();
    documents = new MongoFiscalDocumentRepository(mongo);
    documents.ensureIndexes();
    search = new MongoDocumentSearch(mongo);
    search.ensureIndexes();
  }

  private void nfce(String tenant, String sale, FiscalStatus status, Integer numero, Instant at) {
    FiscalDocument document = new FiscalDocument();
    document.setTenantId(tenant);
    document.setSaleId(sale);
    document.setStatus(status);
    document.setNumero(numero);
    document.setCreatedAt(at);
    document.setAuthorizedXml("<nfe/>");
    documents.save(document);
  }

  private DocumentFilter<FiscalStatus> filter(FiscalStatus status, Integer numero, int page) {
    return new DocumentFilter<>("t1", START, END, status, numero, page, 2);
  }

  @Test
  @DisplayName("Lista só as notas da loja no período, da mais nova para a mais antiga, por página")
  void pages() {
    nfce("t1", "a", FiscalStatus.AUTHORIZED, 1, START);
    nfce("t1", "b", FiscalStatus.REJECTED, 2, START.plus(1, ChronoUnit.DAYS));
    nfce("t1", "c", FiscalStatus.CANCELLED, 3, START.plus(2, ChronoUnit.DAYS));
    nfce("t1", "sem-nota", FiscalStatus.AWAITING_REQUEST, null, START.plus(3, ChronoUnit.DAYS));
    nfce("t1", "depois", FiscalStatus.AUTHORIZED, 4, END);
    nfce("t1", "antes", FiscalStatus.AUTHORIZED, 5, START.minusSeconds(1));
    nfce("t2", "outra-loja", FiscalStatus.AUTHORIZED, 1, START);

    var first = search.nfce(filter(null, null, 0));
    var second = search.nfce(filter(null, null, 1));

    assertThat(first.total()).isEqualTo(3);
    assertThat(first.items()).extracting(FiscalDocument::getSaleId).containsExactly("c", "b");
    assertThat(second.items()).extracting(FiscalDocument::getSaleId).containsExactly("a");
    assertThat(first.items().get(0).getAuthorizedXml()).isNull();
  }

  @Test
  @DisplayName("Filtra por situação e por número")
  void filters() {
    nfce("t1", "a", FiscalStatus.AUTHORIZED, 1, START);
    nfce("t1", "b", FiscalStatus.REJECTED, 2, START);
    nfce("t1", "c", FiscalStatus.AWAITING_REQUEST, null, START);

    assertThat(search.nfce(filter(FiscalStatus.REJECTED, null, 0)).items())
        .extracting(FiscalDocument::getSaleId)
        .containsExactly("b");
    assertThat(search.nfce(filter(FiscalStatus.AWAITING_REQUEST, null, 0)).total()).isEqualTo(1);
    assertThat(search.nfce(filter(null, 1, 0)).items())
        .extracting(FiscalDocument::getSaleId)
        .containsExactly("a");
  }

  @Test
  @DisplayName("Lista as NF-e de devolução e esconde as que não precisaram de nota")
  void returns() {
    MongoReturnDocumentRepository returns = new MongoReturnDocumentRepository(mongo);
    for (ReturnStatus status :
        new ReturnStatus[] {ReturnStatus.AUTHORIZED, ReturnStatus.NOT_REQUIRED}) {
      ReturnDocument document = new ReturnDocument();
      document.setTenantId("t1");
      document.setSaleId("s1");
      document.setReturnId(status.name());
      document.setStatus(status);
      document.setCreatedAt(START);
      returns.save(document);
    }

    var page = search.returns(new DocumentFilter<>("t1", START, END, null, null, 0, 50));

    assertThat(page.items()).extracting(ReturnDocument::getReturnId).containsExactly("AUTHORIZED");
  }
}
