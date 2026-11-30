package com.autoparts.erp.ai;

import com.autoparts.erp.ai.rag.application.KnowledgeChunker;
import com.autoparts.erp.ai.rag.application.KnowledgeIngestionService;
import com.autoparts.erp.ai.rag.persistence.KnowledgeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KnowledgeIngestionServiceUnitTest {

    @Test
    void ingestsUtf8TextAndCreatesPendingDocument() {
        KnowledgeRepository repository = mock(KnowledgeRepository.class);
        UUID expectedId = UUID.randomUUID();
        when(repository.createPendingDocument(
                anyString(), anyString(), anyString(), anyString(),
                anyInt(), anyString(), anyString(), anyString(),
                anyLong(), anyString(), anyList()
        )).thenReturn(expectedId);

        var service = new KnowledgeIngestionService(repository, new KnowledgeChunker());
        var file = new MockMultipartFile(
                "file", "returns.txt", "text/plain",
                "Returns require an invoice number.".getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );

        UUID actual = service.ingest(
                " ret-001 ", " Returns Policy ", "sop", "public", file, "alice"
        );

        assertEquals(expectedId, actual);
        verify(repository).createPendingDocument(
                eq("RET-001"),
                eq("Returns Policy"),
                eq("SOP"),
                eq("TEXT"),
                eq(1),
                eq("PUBLIC"),
                eq("returns.txt"),
                matches("[0-9a-f]{64}"),
                eq((long) file.getSize()),
                eq("alice"),
                argThat(chunks -> !chunks.isEmpty())
        );
    }

    @Test
    void rejectsUnsupportedExtensionBeforePersistence() {
        KnowledgeRepository repository = mock(KnowledgeRepository.class);
        var service = new KnowledgeIngestionService(repository, new KnowledgeChunker());
        var file = new MockMultipartFile("file", "malware.exe", "application/octet-stream",
                new byte[]{1, 2, 3});

        assertThrows(IllegalArgumentException.class,
                () -> service.ingest("DOC-1", "Title", "SOP", "PUBLIC", file, "alice"));
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsBlankExtractedContent() {
        KnowledgeRepository repository = mock(KnowledgeRepository.class);
        var service = new KnowledgeIngestionService(repository, new KnowledgeChunker());
        var file = new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0]);

        assertThrows(IllegalArgumentException.class,
                () -> service.ingest("DOC-1", "Title", "SOP", "PUBLIC", file, "alice"));
        verifyNoInteractions(repository);
    }
}
