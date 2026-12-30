package com.binitech.fiscal.domain;

import java.util.List;

public record DocumentPage<T>(List<T> items, long total, int page, int size) {}
