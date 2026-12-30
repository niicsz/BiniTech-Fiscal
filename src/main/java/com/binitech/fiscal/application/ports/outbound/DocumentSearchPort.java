package com.binitech.fiscal.application.ports.outbound;

import com.binitech.fiscal.domain.DocumentFilter;
import com.binitech.fiscal.domain.DocumentPage;
import com.binitech.fiscal.domain.FiscalDocument;
import com.binitech.fiscal.domain.FiscalStatus;
import com.binitech.fiscal.domain.ReturnDocument;
import com.binitech.fiscal.domain.ReturnStatus;

public interface DocumentSearchPort {

  DocumentPage<FiscalDocument> nfce(DocumentFilter<FiscalStatus> filter);

  DocumentPage<ReturnDocument> returns(DocumentFilter<ReturnStatus> filter);
}
