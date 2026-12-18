package com.autoparts.erp.ai.model;

import java.util.List;

public record OrchestratedResponse(String text, List<Citation> citations) {
}
