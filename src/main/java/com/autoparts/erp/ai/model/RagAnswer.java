package com.autoparts.erp.ai.model;

import java.util.List;

public record RagAnswer(String text, List<Citation> citations) {
}
