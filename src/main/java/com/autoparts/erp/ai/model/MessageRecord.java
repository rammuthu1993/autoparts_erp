package com.autoparts.erp.ai.model;

import java.time.Instant;
import java.util.List;

public record MessageRecord(
        long id,
        String role,
        String content,
        Instant createdAt,
        List<Citation> citations,
        String feedback
) {
    public MessageRecord(long id, String role, String content, Instant createdAt) {
        this(id, role, content, createdAt, List.of(), null);
    }
}
