package com.binitech.fiscal.application.ports.outbound;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface SimplesCalculatorPort {

  Result calculate(Request request);

  record Request(String operationId, LocalDate date, String crt, List<RequestItem> items) {}

  record RequestItem(
      int number,
      String activity,
      String classTrib,
      String ncm,
      BigDecimal base,
      BigDecimal ibsRate,
      BigDecimal cbsRate) {}

  record Result(List<ResultItem> items) {}

  record ResultItem(
      int number,
      String state,
      BigDecimal base,
      BigDecimal ibsRate,
      BigDecimal ibsValue,
      BigDecimal cbsRate,
      BigDecimal cbsValue,
      List<String> errors) {

    public boolean calculated() {
      return "CALCULADO".equals(state);
    }
  }

  class UnavailableException extends RuntimeException {
    public UnavailableException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
