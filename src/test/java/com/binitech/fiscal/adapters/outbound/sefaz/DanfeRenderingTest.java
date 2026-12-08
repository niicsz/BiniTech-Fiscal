package com.binitech.fiscal.adapters.outbound.sefaz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.swconsultoria.nfe.exception.DanfeException;
import br.com.swconsultoria.nfe.impressao.v2.ImpressaoDanfeV2DTO;
import br.com.swconsultoria.nfe.impressao.v2.ImpressaoDanfeV2Util;
import br.com.swconsultoria.nfe.schemas.TEnviNFe;
import br.com.swconsultoria.nfe.schemas.TProtNFe;
import br.com.swconsultoria.nfe.util.XmlNfeUtil;
import com.binitech.fiscal.application.ports.outbound.SefazPort.Credentials;
import com.binitech.fiscal.config.SchemaDirectory;
import com.binitech.fiscal.domain.Address;
import com.binitech.fiscal.domain.FiscalDocument;
import com.binitech.fiscal.domain.FiscalStatus;
import com.binitech.fiscal.domain.Issuer;
import com.binitech.fiscal.domain.PreparedNfce;
import com.binitech.fiscal.domain.SaleSnapshot;
import com.binitech.fiscal.domain.SimplesTaxation;
import com.binitech.fiscal.domain.StoredCertificate;
import com.binitech.fiscal.domain.TaxRegime;
import com.binitech.fiscal.domain.exception.BusinessException;
import com.binitech.fiscal.support.TestCertificates;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DanfeRenderingTest {

  @Test
  @DisplayName("Gera o cupom NFC-e em PDF a partir do XML autorizado")
  void rendersDanfePdf() throws Exception {
    byte[] pdf = render(TaxRegime.MEI, null);

    java.nio.file.Files.write(java.nio.file.Path.of("target", "danfe-nfce-exemplo.pdf"), pdf);
    assertThat(pdf).hasSizeGreaterThan(1000);
    assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
    assertThat(text(pdf)).contains("Loja Teste Ltda").doesNotContain("(+) CBS");
  }

  @Test
  @DisplayName("Cupom da NFC-e do Simples imprime o IBS e a CBS do gTribSN")
  void rendersSimplesDanfePdf() throws Exception {
    byte[] pdf =
        render(
            TaxRegime.SIMPLES_NACIONAL,
            new SimplesTaxation(
                List.of(
                    new SimplesTaxation.Item(
                        1,
                        "01",
                        "000001",
                        new BigDecimal("18.90"),
                        new BigDecimal("1.25"),
                        new BigDecimal("0.24"),
                        new BigDecimal("2.75"),
                        new BigDecimal("0.52")))));

    java.nio.file.Files.write(java.nio.file.Path.of("target", "danfe-nfce-simples.pdf"), pdf);
    assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
    assertThat(text(pdf)).contains("(+) CBS R$ 0,52", "(+) IBS R$ 0,24");
  }

  private static String text(byte[] pdf) throws Exception {
    try (PDDocument document = PDDocument.load(pdf)) {
      return new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
    }
  }

  @Test
  @DisplayName("Cupom só embute logo e QR Code como imagem data URI")
  void embedsOnlyDataUriImages() throws Exception {
    ImpressaoDanfeV2DTO impressao =
        ImpressaoDanfeV2Util.impressaoPadraoNFCe(nfeProc(TaxRegime.MEI, null));
    impressao.setTemplate(HtmlDanfeAdapter.NFCE_TEMPLATE);

    String html = ImpressaoDanfeV2Util.gerarHtml(impressao);

    assertThat(html.split("<img ", -1)).hasSize(3);
    assertThat(html.split("src=\"data:image/png;base64,", -1)).hasSize(3);
  }

  @Test
  @DisplayName("XML acima do teto não chega ao renderizador")
  void rejectsOversizedXml() {
    String xml = "x".repeat(HtmlDanfeAdapter.MAX_XML_CHARS + 1);
    HtmlDanfeAdapter adapter = new HtmlDanfeAdapter();

    assertThatThrownBy(() -> adapter.render(xml)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> adapter.renderNfe(xml)).isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("XML com DOCTYPE e entidade externa é recusado antes de renderizar")
  void rejectsXmlWithDoctype() {
    String xml =
        "<?xml version=\"1.0\"?><!DOCTYPE nfeProc [<!ENTITY xxe SYSTEM \"file:///etc/hostname\">]>"
            + "<nfeProc><NFe><infNFe><ide><mod>65</mod></ide><emit><xNome>&xxe;</xNome></emit>"
            + "</infNFe></NFe></nfeProc>";
    HtmlDanfeAdapter adapter = new HtmlDanfeAdapter();
    ImpressaoDanfeV2DTO impressao = ImpressaoDanfeV2Util.impressaoPadraoNFCe(xml);

    assertThatThrownBy(() -> ImpressaoDanfeV2Util.gerarHtml(impressao))
        .isInstanceOf(DanfeException.class)
        .hasMessageContaining("disallow-doctype-decl");
    assertThatThrownBy(() -> adapter.render(xml)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> adapter.renderNfe(xml)).isInstanceOf(BusinessException.class);
  }

  private static byte[] render(TaxRegime regime, SimplesTaxation simples) throws Exception {
    return new HtmlDanfeAdapter().render(nfeProc(regime, simples));
  }

  private static String nfeProc(TaxRegime regime, SimplesTaxation simples) throws Exception {
    String cnpj = "11222333000181";
    JavaNfeSefazAdapter adapter =
        new JavaNfeSefazAdapter(SchemaDirectory.extract(), 5000, new NfceXmlBuilder(null));
    Credentials credentials =
        new Credentials(TestCertificates.pfx(cnpj, "LOJA TESTE LTDA", "123", 365), "123");

    Issuer issuer = new Issuer();
    issuer.setTenantId("t1");
    issuer.setCnpj(cnpj);
    issuer.setRazaoSocial("Loja Teste Ltda");
    issuer.setInscricaoEstadual("123456789110");
    issuer.setRegime(regime);
    issuer.setAddress(
        new Address("Rua Rio Xingu", "400", null, "Centro", "3534401", "Osasco", "SP", "06020000"));
    issuer.setSerie(1);
    issuer.setEnvironment(2);
    issuer.setCertificate(new StoredCertificate("x", "y", "LOJA", LocalDate.now().plusDays(30)));

    FiscalDocument document = new FiscalDocument();
    document.setStatus(FiscalStatus.PENDING);
    document.setSerie(1);
    document.setNumero(7);
    document.setCnf("87654321");
    document.setTpEmis("1");
    document.setIssuedAt(Instant.now());
    document.setSale(
        new SaleSnapshot(
            "t1",
            "s1",
            Instant.now(),
            null,
            null,
            List.of(
                new SaleSnapshot.Item(
                    "p1",
                    "Café 500g",
                    null,
                    "09012100",
                    null,
                    null,
                    "UN",
                    BigDecimal.ONE,
                    new BigDecimal("18.90"),
                    new BigDecimal("18.90"),
                    null,
                    null)),
            List.of(new SaleSnapshot.Payment("DEBIT_CARD", new BigDecimal("18.90")))));
    document.setSimplesTaxation(simples);

    PreparedNfce prepared = adapter.prepare(issuer, credentials, document);
    TEnviNFe enviNFe = XmlNfeUtil.xmlToObject(prepared.signedXml(), TEnviNFe.class);
    TProtNFe protocol = new TProtNFe();
    protocol.setVersao("4.00");
    TProtNFe.InfProt infProt = new TProtNFe.InfProt();
    infProt.setTpAmb("2");
    infProt.setVerAplic("SP_NFCE_PL_009_V400");
    infProt.setChNFe(prepared.chave());
    infProt.setDhRecbto("2026-10-31T12:00:01-03:00");
    infProt.setNProt("135260000000001");
    infProt.setCStat("100");
    infProt.setXMotivo("Autorizado o uso da NF-e");
    protocol.setInfProt(infProt);
    return XmlNfeUtil.criaNfeProc(enviNFe, protocol);
  }
}
