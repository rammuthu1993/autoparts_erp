package com.autoparts.erp.ai.model;

import java.time.Instant;
import java.util.UUID;

public record ConversationRecord(UUID id, String title, Instant createdAt, Instant updatedAt) {
}
