package com.autoparts.erp.ai.dto;

import jakarta.validation.constraints.Pattern;

public record MessageFeedbackRequest(
        @Pattern(regexp = "^(UP|DOWN)$", message = "Feedback must be UP or DOWN")
        String feedback
) {
}
