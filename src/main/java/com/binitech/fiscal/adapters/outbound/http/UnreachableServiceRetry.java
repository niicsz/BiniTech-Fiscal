package com.binitech.fiscal.adapters.outbound.http;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

public class UnreachableServiceRetry {
  private static final Logger log = LoggerFactory.getLogger(UnreachableServiceRetry.class);

  private final String service;
  private final List<Duration> pauses;
  private final Pause pause;

  public UnreachableServiceRetry(String service, List<Duration> pauses) {
    this(service, pauses, duration -> Thread.sleep(duration));
  }

  UnreachableServiceRetry(String service, List<Duration> pauses, Pause pause) {
    this.service = service;
    this.pauses = List.copyOf(pauses);
    this.pause = pause;
  }

  public <T> T call(Supplier<T> request) {
    for (Duration wait : pauses) {
      try {
        return request.get();
      } catch (RestClientException failure) {
        if (!neverProcessed(failure)) {
          throw failure;
        }
        log.warn("{} inacessível, nova tentativa em {} ms", service, wait.toMillis());
        await(wait, failure);
      }
    }
    return request.get();
  }

  private void await(Duration wait, RestClientException failure) {
    try {
      pause.await(wait);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      failure.addSuppressed(interrupted);
      throw failure;
    }
  }

  private static boolean neverProcessed(RestClientException failure) {
    if (failure instanceof RestClientResponseException response) {
      int status = response.getStatusCode().value();
      return status == 502 || status == 503;
    }
    return failure instanceof ResourceAccessException && connectionNotOpened(failure.getCause());
  }

  private static boolean connectionNotOpened(Throwable cause) {
    return cause instanceof ConnectException
        || cause instanceof UnknownHostException
        || cause instanceof NoRouteToHostException
        || (cause instanceof SocketTimeoutException
            && String.valueOf(cause.getMessage()).toLowerCase(Locale.ROOT).startsWith("connect"));
  }

  @FunctionalInterface
  interface Pause {
    void await(Duration duration) throws InterruptedException;
  }
}
