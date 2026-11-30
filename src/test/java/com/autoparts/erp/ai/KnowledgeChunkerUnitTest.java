package com.autoparts.erp.ai;

import com.autoparts.erp.ai.rag.application.KnowledgeChunker;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class KnowledgeChunkerUnitTest {

    private final KnowledgeChunker chunker = new KnowledgeChunker();

    @Test
    void returnsEmptyForNullOrBlankInput() {
        assertTrue(chunker.chunk(null).isEmpty());
        assertTrue(chunker.chunk(" \n ").isEmpty());
    }

    @Test
    void assignsMarkdownHeadingsToFollowingContent() {
        var chunks = chunker.chunk("# Policy\r\n\r\nA\u0000B");

        assertEquals(2, chunks.size());
        assertEquals("Returns", chunks.get(0).sectionTitle());
        assertEquals("Approval", chunks.get(1).sectionTitle());
        assertTrue(chunks.get(0).content().contains("invoice number"));
    }

    @Test
    void splitsOversizedParagraphIntoBoundedOverlappingChunks() {
        String paragraph = ("Warranty claims require the original invoice and inspection. ").repeat(100);
        var chunks = chunker.chunk(paragraph);

        assertTrue(chunks.size() > 1);
        assertTrue(chunks.stream().allMatch(chunk -> chunk.content().length() <= 1_800));
        assertTrue(chunks.stream().allMatch(chunk -> chunk.tokenCount() > 0));
    }

    @Test
    void normalizesLineEndingsAndNullCharacters() {
        var chunks = chunker.chunk("# Policy\r\n\r\nA\u0000B");
        assertEquals(1, chunks.size());
        assertTrue(chunks.getFirst().content().contains("A B"));
    }
}
