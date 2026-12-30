package com.binitech.fiscal.adapters.outbound.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

class UnreachableServiceRetryTest {
  private final List<Duration> waited = new ArrayList<>();
  private final UnreachableServiceRetry retry =
      new UnreachableServiceRetry(
          "PDV", List.of(Duration.ofMillis(10), Duration.ofMillis(20)), waited::add);

  static Stream<RestClientException> neverProcessed() {
    return Stream.of(
        network(new ConnectException("Connection refused")),
        network(new UnknownHostException("pdv")),
        network(new NoRouteToHostException("pdv")),
        network(new SocketTimeoutException("Connect timed out")),
        new HttpServerErrorException(HttpStatus.BAD_GATEWAY),
        new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE));
  }

  static Stream<RestClientException> maybeProcessed() {
    return Stream.of(
        network(new SocketTimeoutException("Read timed out")),
        network(new SocketException("Connection reset")),
        new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR),
        new HttpServerErrorException(HttpStatus.GATEWAY_TIMEOUT),
        new HttpClientErrorException(HttpStatus.UNAUTHORIZED));
  }

  @ParameterizedTest
  @MethodSource("neverProcessed")
  @DisplayName("Repete quando o pedido não chegou a ser processado")
  void retriesWhenNeverProcessed(RestClientException failure) {
    AtomicInteger calls = new AtomicInteger();

    assertThat(retry.call(failing(calls, 2, failure))).isEqualTo("ok");
    assertThat(calls).hasValue(3);
    assertThat(waited).containsExactly(Duration.ofMillis(10), Duration.ofMillis(20));
  }

  @ParameterizedTest
  @MethodSource("maybeProcessed")
  @DisplayName("Não repete quando o pedido pode ter sido processado")
  void doesNotRetryWhenMaybeProcessed(RestClientException failure) {
    AtomicInteger calls = new AtomicInteger();
    Supplier<String> request = failing(calls, 1, failure);

    assertThatThrownBy(() -> retry.call(request)).isSameAs(failure);
    assertThat(calls).hasValue(1);
    assertThat(waited).isEmpty();
  }

  @Test
  @DisplayName("Desiste depois da última tentativa")
  void givesUp() {
    AtomicInteger calls = new AtomicInteger();
    RestClientException failure = network(new ConnectException("Connection refused"));
    Supplier<String> request = failing(calls, 9, failure);

    assertThatThrownBy(() -> retry.call(request)).isSameAs(failure);
    assertThat(calls).hasValue(3);
  }

  @Test
  @DisplayName("Interrupção encerra a espera e mantém o sinal na thread")
  void stopsWhenInterrupted() {
    RestClientException failure = network(new ConnectException("Connection refused"));
    UnreachableServiceRetry interrupted =
        new UnreachableServiceRetry(
            "PDV",
            List.of(Duration.ofMillis(10)),
            duration -> {
              throw new InterruptedException();
            });
    Supplier<String> request = failing(new AtomicInteger(), 9, failure);

    assertThatThrownBy(() -> interrupted.call(request)).isSameAs(failure);
    assertThat(Thread.interrupted()).isTrue();
  }

  private static Supplier<String> failing(
      AtomicInteger calls, int failures, RestClientException failure) {
    return () -> {
      if (calls.incrementAndGet() <= failures) {
        throw failure;
      }
      return "ok";
    };
  }

  private static ResourceAccessException network(IOException cause) {
    return new ResourceAccessException("falha", cause);
  }
}
