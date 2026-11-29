package com.autoparts.erp.ai.runtime.rag;

import java.util.UUID;

public record KnowledgeEvidence(UUID documentId, String documentCode, String title,
                                int version, String sectionTitle, String text, double rank) { }
