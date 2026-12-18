package com.autoparts.erp.ai.model;

import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

public record ActiveRun(String owner, AtomicBoolean cancelled, Future<?> future) {
}
