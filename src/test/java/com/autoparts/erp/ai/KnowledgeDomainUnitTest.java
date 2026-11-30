package com.autoparts.erp.ai;

import com.autoparts.erp.ai.rag.domain.KnowledgeChunk;
import com.autoparts.erp.ai.rag.domain.KnowledgeEvidence;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class KnowledgeDomainUnitTest {

    @Test
    void validatesChunkIdentityVersionAndRank() {
        UUID documentId = UUID.randomUUID();
        var chunk = new KnowledgeChunk(
                1, documentId, "POL-001", "Returns", 1,
                "Refunds", "Refund policy content", 10, 0.75
        );

        assertEquals(documentId, chunk.documentId());
        assertThrows(IllegalArgumentException.class, () ->
                new KnowledgeChunk(1, documentId, "DOC", "Title", 0,
                        "General", "Content", 1, 0.1));
        assertThrows(IllegalArgumentException.class, () ->
                new KnowledgeChunk(1, documentId, "DOC", "Title", 1,
                        "General", "Content", 1, Double.NaN));
    }

    @Test
    void evidenceIsImmutableAndReportsSize() {
        UUID documentId = UUID.randomUUID();
        var chunk = new KnowledgeChunk(
                1, documentId, "POL-001", "Returns", 1,
                "Refunds", "Refund policy content", 10, 0.75
        );
        var mutable = new ArrayList<>(List.of(chunk));
        var evidence = new KnowledgeEvidence(mutable);
        mutable.clear();

        assertEquals(1, evidence.size());
        assertFalse(evidence.isEmpty());
        assertThrows(UnsupportedOperationException.class,
                () -> evidence.chunks().clear());
        assertTrue(new KnowledgeEvidence(null).isEmpty());
    }
}
