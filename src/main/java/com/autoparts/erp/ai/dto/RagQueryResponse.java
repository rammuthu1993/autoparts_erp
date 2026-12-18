package com.autoparts.erp.ai.dto;

import java.util.List;

public record RagQueryResponse(String answer, List<CitationDto> citations) {
}
