package com.autoparts.erp.ai.model;

import java.time.Instant;

public record MessageRecord(long id, String role, String content, Instant createdAt) {
}
