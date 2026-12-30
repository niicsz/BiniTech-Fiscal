package com.binitech.fiscal.adapters.outbound.persistence;

import com.binitech.fiscal.application.ports.outbound.DocumentSearchPort;
import com.binitech.fiscal.domain.DocumentFilter;
import com.binitech.fiscal.domain.DocumentPage;
import com.binitech.fiscal.domain.FiscalDocument;
import com.binitech.fiscal.domain.FiscalStatus;
import com.binitech.fiscal.domain.ReturnDocument;
import com.binitech.fiscal.domain.ReturnStatus;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

public class MongoDocumentSearch implements DocumentSearchPort {

  private static final String TENANT_ID = "tenantId";
  private static final String CREATED_AT = "createdAt";
  private static final String[] HEAVY_FIELDS = {
    "signedXml", "authorizedXml", "cancelXml", "sale", "snapshot", "simplesTaxation"
  };

  private final MongoTemplate mongo;

  public MongoDocumentSearch(MongoTemplate mongo) {
    this.mongo = mongo;
  }

  public void ensureIndexes() {
    for (String collection :
        new String[] {
          MongoFiscalDocumentRepository.COLLECTION, MongoReturnDocumentRepository.COLLECTION
        }) {
      mongo
          .indexOps(collection)
          .createIndex(
              new Index()
                  .on(TENANT_ID, Sort.Direction.ASC)
                  .on(CREATED_AT, Sort.Direction.DESC)
                  .named("idx_tenant_created"));
    }
  }

  @Override
  public DocumentPage<FiscalDocument> nfce(DocumentFilter<FiscalStatus> filter) {
    return search(
        filter,
        FiscalStatus.AWAITING_REQUEST,
        FiscalDocument.class,
        MongoFiscalDocumentRepository.COLLECTION);
  }

  @Override
  public DocumentPage<ReturnDocument> returns(DocumentFilter<ReturnStatus> filter) {
    return search(
        filter,
        ReturnStatus.NOT_REQUIRED,
        ReturnDocument.class,
        MongoReturnDocumentRepository.COLLECTION);
  }

  private <T, S extends Enum<S>> DocumentPage<T> search(
      DocumentFilter<S> filter, S withoutDocument, Class<T> type, String collection) {
    Criteria criteria =
        Criteria.where(TENANT_ID)
            .is(filter.tenantId())
            .and(CREATED_AT)
            .gte(filter.from())
            .lt(filter.until());
    if (filter.status() == null) {
      criteria.and("status").ne(withoutDocument.name());
    } else {
      criteria.and("status").is(filter.status().name());
    }
    if (filter.numero() != null) {
      criteria.and("numero").is(filter.numero());
    }
    long total = mongo.count(Query.query(criteria), collection);
    Query page =
        Query.query(criteria)
            .with(Sort.by(Sort.Direction.DESC, CREATED_AT, "_id"))
            .skip((long) filter.page() * filter.size())
            .limit(filter.size());
    page.fields().exclude(HEAVY_FIELDS);
    return new DocumentPage<>(
        mongo.find(page, type, collection), total, filter.page(), filter.size());
  }
}
