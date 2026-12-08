package com.binitech.fiscal.adapters.outbound.sefaz;

import br.com.swconsultoria.nfe.impressao.v2.ImpressaoDanfeV2DTO;
import br.com.swconsultoria.nfe.impressao.v2.ImpressaoDanfeV2Util;
import com.binitech.fiscal.application.ports.outbound.DanfePort;
import com.binitech.fiscal.domain.exception.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HtmlDanfeAdapter implements DanfePort {

  static final String NFCE_TEMPLATE = "binitech-nfce";
  static final int MAX_XML_CHARS = 1_000_000;

  private static final Logger log = LoggerFactory.getLogger(HtmlDanfeAdapter.class);

  @Override
  public byte[] render(String xml) {
    requireBounded(xml);
    try {
      ImpressaoDanfeV2DTO impressao = ImpressaoDanfeV2Util.impressaoPadraoNFCe(xml);
      impressao.setTemplate(NFCE_TEMPLATE);
      return ImpressaoDanfeV2Util.impressaoPdfByte(impressao);
    } catch (RuntimeException | LinkageError e) {
      log.error("Falha ao gerar o DANFE da NFC-e: {}", e.getClass().getName());
      log.debug("Detalhe da falha do DANFE da NFC-e", e);
      throw new BusinessException("Não foi possível gerar o cupom da NFC-e.");
    }
  }

  @Override
  public byte[] renderNfe(String xml) {
    requireBounded(xml);
    try {
      return ImpressaoDanfeV2Util.impressaoPdfByte(ImpressaoDanfeV2Util.impressaoPadraoNFe(xml));
    } catch (RuntimeException | LinkageError e) {
      log.error("Falha ao gerar o DANFE da NF-e: {}", e.getClass().getName());
      log.debug("Detalhe da falha do DANFE da NF-e", e);
      throw new BusinessException("Não foi possível gerar o DANFE da NF-e de devolução.");
    }
  }

  private static void requireBounded(String xml) {
    if (xml == null || xml.length() > MAX_XML_CHARS) {
      throw new BusinessException("XML da nota inválido para gerar o DANFE.");
    }
  }
}
