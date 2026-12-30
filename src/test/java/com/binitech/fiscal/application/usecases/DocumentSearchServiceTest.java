package com.binitech.fiscal.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.binitech.fiscal.application.ports.inbound.DocumentSearchUseCase.Period;
import com.binitech.fiscal.application.ports.outbound.DocumentSearchPort;
import com.binitech.fiscal.domain.DocumentFilter;
import com.binitech.fiscal.domain.FiscalStatus;
import com.binitech.fiscal.domain.exception.BusinessException;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DocumentSearchServiceTest {

  private final DocumentSearchPort port = mock(DocumentSearchPort.class);
  private final DocumentSearchService service = new DocumentSearchService(port);

  @Test
  @DisplayName("O período cobre os dias inteiros no horário de Brasília")
  void wholeDays() {
    LocalDate day = LocalDate.of(2026, 12, 30);

    service.nfce("t1", new Period(day, day), FiscalStatus.AUTHORIZED, 7, 2);

    verify(port)
        .nfce(
            new DocumentFilter<>(
                "t1",
                Instant.parse("2026-12-30T03:00:00Z"),
                Instant.parse("2026-12-31T03:00:00Z"),
                FiscalStatus.AUTHORIZED,
                7,
                2,
                50));
  }

  @Test
  @DisplayName("Recusa período invertido ou maior que um ano")
  void invalidPeriods() {
    LocalDate day = LocalDate.of(2026, 12, 30);
    Period inverted = new Period(day, day.minusDays(1));
    Period tooLong = new Period(day.minusDays(367), day);

    assertThatThrownBy(() -> service.nfce("t1", inverted, null, null, 0))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.returns("t1", tooLong, null, null, 0))
        .isInstanceOf(BusinessException.class);
    verify(port, never()).nfce(any());
    assertThat(DocumentSearchService.PAGE_SIZE).isEqualTo(50);
  }
}
