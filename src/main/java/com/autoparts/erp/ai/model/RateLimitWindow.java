package com.autoparts.erp.ai.model;

import java.util.concurrent.atomic.AtomicInteger;

public record RateLimitWindow(long windowStartMs, AtomicInteger count) {
}
