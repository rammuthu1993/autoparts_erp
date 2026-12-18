package com.autoparts.erp.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RagQueryRequest(@NotBlank @Size(max = 4000) String question) {
}
