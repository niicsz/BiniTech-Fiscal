package com.binitech.fiscal.domain;

import java.time.Instant;

public record DocumentFilter<S extends Enum<S>>(
    String tenantId, Instant from, Instant until, S status, Integer numero, int page, int size) {}
