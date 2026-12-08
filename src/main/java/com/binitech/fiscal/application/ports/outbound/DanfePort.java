package com.binitech.fiscal.application.ports.outbound;

public interface DanfePort {
  byte[] render(String xml);

  byte[] renderNfe(String xml);
}
