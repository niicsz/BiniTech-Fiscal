package com.binitech.fiscal.adapters.outbound.sefaz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.swconsultoria.nfe.schemas.TEnviNFe;
import br.com.swconsultoria.nfe.schemas.TNFe;
import com.binitech.fiscal.application.ports.outbound.SefazPort.Credentials;
import com.binitech.fiscal.config.SchemaDirectory;
import com.binitech.fiscal.domain.Address;
import com.binitech.fiscal.domain.CertificateInfo;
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
import java.io.File;
import java.io.StringReader;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.bind.JAXBContext;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLInputFactory;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.ls.DOMImplementationLS;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

class NfceSigningTest {

  private static final String CNPJ = "11222333000181";
  private static final String PASSWORD = "senha-teste";
  private static final String NFE_NS = "http://www.portalfiscal.inf.br/nfe";
  private static String schemas;
  private static JavaNfeSefazAdapter adapter;
  private static Credentials credentials;

  @BeforeAll
  static void setUp() throws Exception {
    schemas = SchemaDirectory.extract();
    adapter =
        new JavaNfeSefazAdapter(
            schemas,
            5000,
            new NfceXmlBuilder(
                new NfceXmlBuilder.ResponsibleTechnician(
                    "68053458000142",
                    "Nicolas Bini",
                    "contato@binitechpdv.com.br",
                    "11958710404")));
    credentials =
        new Credentials(
            TestCertificates.pfx(CNPJ, "MERCADINHO TESTE LTDA", PASSWORD, 365), PASSWORD);
  }

  private Issuer issuer() {
    Issuer issuer = new Issuer();
    issuer.setTenantId("t1");
    issuer.setCnpj(CNPJ);
    issuer.setRazaoSocial("Mercadinho Teste Ltda");
    issuer.setNomeFantasia("Mercadinho São João");
    issuer.setInscricaoEstadual("123456789110");
    issuer.setRegime(TaxRegime.SIMPLES_NACIONAL);
    issuer.setAddress(
        new Address("Rua Rio Xingu", "400", null, "Centro", "3534401", "Osasco", "SP", "06020000"));
    issuer.setTelefone("11958710404");
    issuer.setSerie(1);
    issuer.setEnvironment(2);
    issuer.setDefaultNcm("21069090");
    issuer.setCertificate(
        new StoredCertificate("x", "y", "MERCADINHO TESTE LTDA", LocalDate.now().plusDays(300)));
    return issuer;
  }

  private FiscalDocument document(String tpEmis, String cpf, String csosn) {
    SaleSnapshot sale =
        new SaleSnapshot(
            "t1",
            "sale-1",
            Instant.now(),
            cpf,
            "João da Silva",
            List.of(
                new SaleSnapshot.Item(
                    "p1",
                    "Refrigerante Guaraná 350ml",
                    "7894900011517",
                    "22021000",
                    null,
                    csosn,
                    "UN",
                    new BigDecimal("2"),
                    new BigDecimal("5.50"),
                    new BigDecimal("11.00"),
                    null,
                    null),
                new SaleSnapshot.Item(
                    "p2",
                    "Pão francês & cia <kg>",
                    "123",
                    null,
                    null,
                    null,
                    "KG",
                    new BigDecimal("1"),
                    new BigDecimal("9.00"),
                    new BigDecimal("9.00"),
                    null,
                    null)),
            List.of(
                new SaleSnapshot.Payment("PIX", new BigDecimal("5.00")),
                new SaleSnapshot.Payment("CASH", new BigDecimal("20.00"))));
    FiscalDocument document = new FiscalDocument();
    document.setTenantId("t1");
    document.setSaleId("sale-1");
    document.setStatus(FiscalStatus.PENDING);
    document.setSale(sale);
    document.setConsumerCpf(cpf);
    document.setEnvironment(2);
    document.setSerie(1);
    document.setNumero(42);
    document.setCnf("12345678");
    document.setTpEmis(tpEmis);
    document.setIssuedAt(Instant.now());
    return document;
  }

  @Test
  @DisplayName("Desconto e acréscimo do item saem em vDesc e vOutro e entram no total da nota")
  void discountAndSurchargeEnterTheTotals() {
    FiscalDocument document = document("1", null, null);
    SaleSnapshot original = document.getSale();
    SaleSnapshot.Item first = original.items().get(0);
    SaleSnapshot.Item second = original.items().get(1);
    document.setSale(
        new SaleSnapshot(
            original.tenantId(),
            original.saleId(),
            original.occurredAt(),
            null,
            null,
            List.of(
                new SaleSnapshot.Item(
                    first.code(),
                    first.description(),
                    first.barcode(),
                    first.ncm(),
                    first.cfop(),
                    first.csosn(),
                    first.unit(),
                    first.quantity(),
                    first.unitPrice(),
                    first.total(),
                    new BigDecimal("1.50"),
                    null),
                new SaleSnapshot.Item(
                    second.code(),
                    second.description(),
                    second.barcode(),
                    second.ncm(),
                    second.cfop(),
                    second.csosn(),
                    second.unit(),
                    second.quantity(),
                    second.unitPrice(),
                    second.total(),
                    null,
                    new BigDecimal("0.90"))),
            List.of(new SaleSnapshot.Payment("CASH", new BigDecimal("20.00")))));

    PreparedNfce prepared = adapter.prepare(issuer(), credentials, document);

    assertThat(prepared.signedXml())
        .contains("<vUnTrib>5.5000</vUnTrib><vDesc>1.50</vDesc>")
        .contains("<vProd>9.00</vProd>")
        .contains("<vUnTrib>9.0000</vUnTrib><vOutro>0.90</vOutro>")
        .contains("<vProd>20.00</vProd>")
        .contains("<vDesc>1.50</vDesc>")
        .contains("<vNF>19.40</vNF>")
        .contains("<vTroco>0.60</vTroco>");
  }

  @Test
  @DisplayName("Monta, assina e valida no XSD uma NFC-e normal de homologação")
  void signsAndValidatesNormalNfce() {
    PreparedNfce prepared = adapter.prepare(issuer(), credentials, document("1", null, null));

    assertThat(prepared.chave()).hasSize(44).startsWith("35").contains(CNPJ);
    assertThat(prepared.chave().substring(20, 22)).isEqualTo("65");
    assertThat(prepared.chave().substring(34, 35)).isEqualTo("1");
    assertThat(prepared.signedXml())
        .contains("<Signature")
        .contains("<tpAmb>2</tpAmb>")
        .contains("<mod>65</mod>")
        .contains("<CRT>1</CRT>")
        .contains("<CSOSN>102</CSOSN>")
        .contains(NfceXmlBuilder.HOMOLOGATION_ITEM)
        .contains("<NCM>21069090</NCM>")
        .contains("<cEAN>SEM GTIN</cEAN>")
        .contains("<cEAN>7894900011517</cEAN>")
        .contains("<vNF>20.00</vNF>")
        .contains("<tPag>17</tPag>")
        .contains("<tpIntegra>2</tpIntegra>")
        .contains("<vTroco>5.00</vTroco>")
        .contains("<infRespTec>")
        .contains("<qrCode>")
        .doesNotContain("<dest>");
    assertThat(prepared.qrCode()).contains("?p=" + prepared.chave() + "|3|2");
    assertThat(prepared.urlChave()).isNotBlank();
  }

  @Test
  @DisplayName("Crédito na loja sai como tipo 21, e a nota continua válida no XSD")
  void storeCreditUsesItsOwnPaymentType() {
    FiscalDocument document = document("1", null, null);
    SaleSnapshot original = document.getSale();
    document.setSale(
        new SaleSnapshot(
            original.tenantId(),
            original.saleId(),
            original.occurredAt(),
            original.consumerCpf(),
            original.consumerName(),
            original.items(),
            java.util.List.of(
                new SaleSnapshot.Payment("STORE_CREDIT", new java.math.BigDecimal("12.00")),
                new SaleSnapshot.Payment("CASH", new java.math.BigDecimal("10.00"))),
            original.operatorName()));

    assertThat(adapter.prepare(issuer(), credentials, document).signedXml())
        .contains("<tPag>21</tPag><vPag>12.00</vPag>")
        .contains("<tPag>01</tPag><vPag>10.00</vPag>")
        .contains("<vTroco>2.00</vTroco>")
        .doesNotContain("<card>");
  }

  @Test
  @DisplayName("Mensagem de rodapé e operador saem em infCpl, e a nota continua válida no XSD")
  void footerAndOperatorGoToComplementaryInfo() {
    Issuer issuer = issuer();
    issuer.setFooterMessage("Obrigado pela preferência! {loja} em {data}");
    issuer.setShowOperator(true);
    FiscalDocument document = document("1", null, null);
    SaleSnapshot original = document.getSale();
    document.setSale(
        new SaleSnapshot(
            original.tenantId(),
            original.saleId(),
            original.occurredAt(),
            original.consumerCpf(),
            original.consumerName(),
            original.items(),
            original.payments(),
            "Ana Lúcia"));
    String day =
        java.time.LocalDate.ofInstant(
                document.getIssuedAt(), java.time.ZoneId.of("America/Sao_Paulo"))
            .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));

    PreparedNfce prepared = adapter.prepare(issuer, credentials, document);

    assertThat(prepared.signedXml())
        .contains(
            "<infAdic><infCpl>Obrigado pela preferencia! Mercadinho Sao Joao em "
                + day
                + " | Operador: Ana Lucia</infCpl></infAdic>");
    assertThat(adapter.prepare(issuer(), credentials, document("1", null, null)).signedXml())
        .doesNotContain("<infAdic>");
  }

  @Test
  @DisplayName("NFC-e em contingência offline leva tpEmis 9, justificativa e QR Code assinado")
  void signsContingencyNfce() {
    PreparedNfce prepared =
        adapter.prepare(issuer(), credentials, document("9", "52998224725", "500"));

    assertThat(prepared.chave().substring(34, 35)).isEqualTo("9");
    assertThat(prepared.signedXml())
        .contains("<tpEmis>9</tpEmis>")
        .contains("<xJust>")
        .contains("<dhCont>")
        .contains("<CPF>52998224725</CPF>")
        .contains(NfceXmlBuilder.HOMOLOGATION_NAME)
        .contains("<CSOSN>500</CSOSN>");
    assertThat(prepared.qrCode())
        .matches(
            ".*\\?p=" + prepared.chave() + "\\|3\\|2\\|\\d{2}\\|20\\.00\\|2\\|52998224725\\|.+");
  }

  @Test
  @DisplayName("Produto sem NCM e sem NCM padrão é recusado antes de chegar na SEFAZ")
  void missingNcmIsRejected() {
    Issuer issuer = issuer();
    issuer.setDefaultNcm(null);

    assertThatThrownBy(() -> adapter.prepare(issuer, credentials, document("1", null, null)))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("NCM");
  }

  @Test
  @DisplayName("Lê titular, documento e validade do certificado A1")
  void inspectsCertificate() {
    CertificateInfo info = adapter.inspectCertificate(credentials.pfx(), PASSWORD);

    assertThat(info.validUntil()).isAfter(LocalDate.now().plusDays(300));
    assertThat(info.holder()).containsIgnoringCase("MERCADINHO TESTE LTDA");
    assertThat(info.document()).isEqualTo(CNPJ);
  }

  @Test
  @DisplayName("Senha errada do certificado vira mensagem amigável")
  void wrongPassword() {
    assertThatThrownBy(() -> adapter.inspectCertificate(credentials.pfx(), "errada"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("senha");
  }

  @Test
  @DisplayName("NFC-e do Simples leva cAtivSN nos itens e gTribSN só nos itens calculados")
  void buildsSimplesTaxation() {
    FiscalDocument document = document("1", null, null);
    document.setSimplesTaxation(
        new SimplesTaxation(
            List.of(
                new SimplesTaxation.Item(
                    1,
                    "01",
                    "000001",
                    new BigDecimal("11.00"),
                    new BigDecimal("1.25"),
                    new BigDecimal("0.14"),
                    new BigDecimal("2.7500"),
                    new BigDecimal("0.30")),
                SimplesTaxation.Item.activityOnly(2, "01", "000001"))));

    PreparedNfce prepared = adapter.prepare(issuer(), credentials, document);

    assertThat(prepared.signedXml())
        .contains("<indTot>1</indTot><cAtivSN>01</cAtivSN>")
        .contains(
            "<IBSCBS><CST>000</CST><cClassTrib>000001</cClassTrib><gTribSN>"
                + "<gIBSSN><pIBSSN>1.25</pIBSSN><vIBSSN>0.14</vIBSSN></gIBSSN>"
                + "<gCBSSN><pCBSSN>2.75</pCBSSN><vCBSSN>0.30</vCBSSN></gCBSSN></gTribSN></IBSCBS>")
        .contains(
            "<IBSCBSTot><vBCIBSCBS>11.00</vBCIBSCBS><gTribSN><vIBSSN>0.14</vIBSSN>"
                + "<vCBSSN>0.30</vCBSSN></gTribSN></IBSCBSTot>");
    assertThat(prepared.signedXml().split("<cAtivSN>01</cAtivSN>", -1)).hasSize(3);
    assertThat(prepared.signedXml().split("<IBSCBS>", -1)).hasSize(2);
  }

  @Test
  @DisplayName("Sem nenhum item calculado a NFC-e do Simples não leva o total do gTribSN")
  void simplesWithoutCalculatedItems() {
    FiscalDocument document = document("1", null, null);
    document.setSimplesTaxation(
        new SimplesTaxation(
            List.of(
                SimplesTaxation.Item.activityOnly(1, "01", "000001"),
                SimplesTaxation.Item.activityOnly(2, "01", "000001"))));

    PreparedNfce prepared = adapter.prepare(issuer(), credentials, document);

    assertThat(prepared.signedXml())
        .contains("<cAtivSN>01</cAtivSN>")
        .doesNotContain("<IBSCBS>")
        .doesNotContain("<IBSCBSTot>");
  }

  @Test
  @DisplayName("Consumidor com CNPJ alfanumérico sai no dest e no QR Code de contingência")
  void consumerWithAlphanumericCnpj() throws Exception {
    PreparedNfce prepared =
        adapter.prepare(issuer(), credentials, document("9", "12ABC34501DE35", "500"));

    assertThat(prepared.signedXml())
        .contains("<dest><CNPJ>12ABC34501DE35</CNPJ>")
        .doesNotContain("<CPF>");
    assertThat(prepared.qrCode())
        .matches(
            ".*\\?p=" + prepared.chave() + "\\|3\\|2\\|\\d{2}\\|20\\.00\\|1\\|12ABC34501DE35\\|.+");
    validateEnviNFe(prepared.signedXml());
  }

  @Test
  @DisplayName("Schemas do PL 010h aceitam a NFC-e do Simples com cAtivSN e gTribSN")
  void simplesNacionalFieldsValidateInSchema() throws Exception {
    PreparedNfce prepared = adapter.prepare(issuer(), credentials, document("1", null, null));

    String xml = withSimplesNacionalFields(prepared.signedXml(), "01");
    validateEnviNFe(xml);

    TNFe.InfNFe infNFe = unmarshal(xml).getNFe().get(0).getInfNFe();
    assertThat(infNFe.getDet())
        .allSatisfy(det -> assertThat(det.getProd().getCAtivSN()).isEqualTo("01"));
    assertThat(infNFe.getTotal().getIBSCBSTot().getGTribSN().getVIBSSN()).isEqualTo("0.20");
    assertThat(infNFe.getTotal().getIBSCBSTot().getGTribSN().getVCBSSN()).isEqualTo("0.60");
  }

  @Test
  @DisplayName("Código de atividade do Simples fora da tabela da NT 2026.005 falha no XSD")
  void unknownSimplesActivityFailsSchema() throws Exception {
    PreparedNfce prepared = adapter.prepare(issuer(), credentials, document("1", null, null));

    String xml = withSimplesNacionalFields(prepared.signedXml(), "05");

    assertThatThrownBy(() -> validateEnviNFe(xml))
        .isInstanceOf(SAXException.class)
        .hasMessageContaining("cvc-enumeration-valid")
        .hasMessageContaining("[01, 02, 03, 04, 90]");
  }

  private static String withSimplesNacionalFields(String signedXml, String activity)
      throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setNamespaceAware(true);
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    Document doc = factory.newDocumentBuilder().parse(new InputSource(new StringReader(signedXml)));

    NodeList items = doc.getElementsByTagNameNS(NFE_NS, "det");
    String[][] values = {{"0.11", "0.33"}, {"0.09", "0.27"}};
    for (int i = 0; i < items.getLength(); i++) {
      Element det = (Element) items.item(i);
      Element prod = child(det, "prod");
      Node indTot = child(prod, "indTot");
      prod.insertBefore(leaf(doc, "cAtivSN", activity), indTot.getNextSibling());

      Element ibsCbs = doc.createElementNS(NFE_NS, "IBSCBS");
      ibsCbs.appendChild(leaf(doc, "CST", "000"));
      ibsCbs.appendChild(leaf(doc, "cClassTrib", "000001"));
      Element tribSn = doc.createElementNS(NFE_NS, "gTribSN");
      Element ibsSn = doc.createElementNS(NFE_NS, "gIBSSN");
      ibsSn.appendChild(leaf(doc, "pIBSSN", "1.00"));
      ibsSn.appendChild(leaf(doc, "vIBSSN", values[i][0]));
      Element cbsSn = doc.createElementNS(NFE_NS, "gCBSSN");
      cbsSn.appendChild(leaf(doc, "pCBSSN", "3.00"));
      cbsSn.appendChild(leaf(doc, "vCBSSN", values[i][1]));
      tribSn.appendChild(ibsSn);
      tribSn.appendChild(cbsSn);
      ibsCbs.appendChild(tribSn);
      child(det, "imposto").appendChild(ibsCbs);
    }

    Element total = (Element) doc.getElementsByTagNameNS(NFE_NS, "total").item(0);
    Element ibsCbsTot = doc.createElementNS(NFE_NS, "IBSCBSTot");
    ibsCbsTot.appendChild(leaf(doc, "vBCIBSCBS", "20.00"));
    Element totSn = doc.createElementNS(NFE_NS, "gTribSN");
    totSn.appendChild(leaf(doc, "vIBSSN", "0.20"));
    totSn.appendChild(leaf(doc, "vCBSSN", "0.60"));
    ibsCbsTot.appendChild(totSn);
    total.insertBefore(ibsCbsTot, child(total, "ICMSTot").getNextSibling());

    DOMImplementationLS ls = (DOMImplementationLS) doc.getImplementation().getFeature("LS", "3.0");
    return ls.createLSSerializer().writeToString(doc);
  }

  private static Element child(Element parent, String name) {
    return (Element) parent.getElementsByTagNameNS(NFE_NS, name).item(0);
  }

  private static Element leaf(Document doc, String name, String value) {
    Element element = doc.createElementNS(NFE_NS, name);
    element.setTextContent(value);
    return element;
  }

  private static TEnviNFe unmarshal(String xml) throws Exception {
    XMLInputFactory inputs = XMLInputFactory.newFactory();
    inputs.setProperty(XMLInputFactory.SUPPORT_DTD, false);
    inputs.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
    return JAXBContext.newInstance(TEnviNFe.class)
        .createUnmarshaller()
        .unmarshal(inputs.createXMLStreamReader(new StringReader(xml)), TEnviNFe.class)
        .getValue();
  }

  @Test
  @DisplayName("Item vendido por peso sai com KG e quantidade fracionada e passa no XSD")
  void weighedItemValidatesInSchema() throws Exception {
    FiscalDocument document = document("1", null, null);
    document.setSale(
        new SaleSnapshot(
            "t1",
            "sale-1",
            Instant.now(),
            null,
            null,
            List.of(
                new SaleSnapshot.Item(
                    "p3",
                    "Queijo minas frescal",
                    "123",
                    "04069010",
                    null,
                    null,
                    "KG",
                    new BigDecimal("0.350"),
                    new BigDecimal("39.90"),
                    new BigDecimal("13.97"),
                    null,
                    null),
                new SaleSnapshot.Item(
                    "p1",
                    "Refrigerante Guaraná 350ml",
                    "7894900011517",
                    "22021000",
                    null,
                    null,
                    "UN",
                    new BigDecimal("2.000"),
                    new BigDecimal("5.50"),
                    new BigDecimal("11.00"),
                    null,
                    null)),
            List.of(new SaleSnapshot.Payment("CASH", new BigDecimal("24.97")))));

    PreparedNfce prepared = adapter.prepare(issuer(), credentials, document);

    assertThat(prepared.signedXml())
        .contains("<uCom>KG</uCom><qCom>0.3500</qCom><vUnCom>39.9000</vUnCom><vProd>13.97</vProd>")
        .contains("<uTrib>KG</uTrib><qTrib>0.3500</qTrib><vUnTrib>39.9000</vUnTrib>")
        .contains("<uCom>UN</uCom><qCom>2.0000</qCom>")
        .contains("<vProd>24.97</vProd>")
        .contains("<vNF>24.97</vNF>");
    validateEnviNFe(prepared.signedXml());
  }

  private static void validateEnviNFe(String xml) throws Exception {
    SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
    factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
    factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "file");
    var validator = factory.newSchema(new File(schemas, "enviNFe_v4.00.xsd")).newValidator();
    validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
    validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
    validator.validate(new StreamSource(new StringReader(xml)));
  }
}
