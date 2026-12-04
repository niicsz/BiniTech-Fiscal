package com.binitech.fiscal.adapters.inbound.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.binitech.fiscal.adapters.inbound.web.generated.model.ErrorDTO;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

class GlobalExceptionHandlerTest {

  private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

  @Test
  @DisplayName("Rota inexistente responde 404 sem expor o caminho")
  void noResourceReturns404() {
    ResponseEntity<ErrorDTO> response =
        handler.noResource(
            new NoResourceFoundException(HttpMethod.GET, "/nao-existe", "nao-existe"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(response.getBody().getMessage()).doesNotContain("nao-existe");
  }

  @Test
  @DisplayName("Método não suportado responde 405 com o cabeçalho Allow")
  void methodNotSupportedReturns405() {
    ResponseEntity<ErrorDTO> response =
        handler.methodNotAllowed(
            new HttpRequestMethodNotSupportedException("DELETE", List.of("GET", "POST")));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
    assertThat(response.getHeaders().getAllow()).isEqualTo(Set.of(HttpMethod.GET, HttpMethod.POST));
  }
}
