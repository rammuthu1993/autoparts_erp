package com.autoparts.erp.ai;

import com.autoparts.erp.ai.api.AiKnowledgeController;
import com.autoparts.erp.ai.dto.DocumentUploadRequest;
import com.autoparts.erp.ai.model.AiUser;
import com.autoparts.erp.ai.model.KnowledgeChunkRecord;
import com.autoparts.erp.ai.model.KnowledgeDocumentRecord;
import com.autoparts.erp.ai.model.RagAnswer;
import com.autoparts.erp.ai.provider.LlmProviderService;
import com.autoparts.erp.ai.rag.DocumentIngestionService;
import com.autoparts.erp.ai.rag.EmbeddingService;
import com.autoparts.erp.ai.rag.RagService;
import com.autoparts.erp.ai.rag.VectorRepository;
import com.autoparts.erp.ai.security.AiSecurityService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.concurrent.Executors;
class RagWorkflowTest {

    private VectorRepository vectorRepository;
    private EmbeddingService embeddingService;
    private DocumentIngestionService ingestionService;
    private LlmProviderService llmProvider;
    private AiSecurityService securityService;
    private RagService ragService;
    private AiKnowledgeController controller;

    @BeforeEach
    void setUp() {
        vectorRepository = mock(VectorRepository.class);
        embeddingService = mock(EmbeddingService.class);
        llmProvider = mock(LlmProviderService.class);
        securityService = mock(AiSecurityService.class);

        ingestionService = new DocumentIngestionService(
                vectorRepository,
                embeddingService,
                Executors.newVirtualThreadPerTaskExecutor()
        );
        ragService = new RagService(vectorRepository, llmProvider, securityService, embeddingService);
        controller = new AiKnowledgeController(ingestionService, ragService, securityService);
    }

    @Test
    void ingestsMarkdownDocumentWithSectionsAndEmbeddings() throws Exception {
        byte[] content = """
                # Warranty Policy
                Brake pads carry a 12-month replacement warranty against manufacturing defects.

                ## Return Window
                Unused spare parts can be returned within 14 days with original invoice.
                """.getBytes(StandardCharsets.UTF_8);

        MockMultipartFile file = new MockMultipartFile(
                "file", "warranty-policy.md", "text/markdown", content
        );

        when(vectorRepository.nextVersionForCode("WARRANTY_POLICY")).thenReturn(2);
        when(embeddingService.isAvailable()).thenReturn(true);
        when(embeddingService.embedBatch(anyList())).thenReturn(List.of(
                new float[]{0.1f, 0.2f},
                new float[]{0.3f, 0.4f}
        ));
        when(vectorRepository.findDocumentById(any(UUID.class))).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            return Optional.of(sampleDoc(id, "WARRANTY_POLICY", "Warranty Policy", "POLICY", "MARKDOWN", 2, "APPROVED", "COMPLETED", 2));
        });

        var result = ingestionService.ingestDocument(
                file,
                new DocumentUploadRequest(
                        "WARRANTY_POLICY", "Warranty Policy", "POLICY", "PUBLIC", true, null, null
                ),
                "admin",
                true
        );

        assertEquals("WARRANTY_POLICY", result.documentCode());
        assertEquals(2, result.version());
        assertEquals("APPROVED", result.approvalStatus());
        assertEquals("COMPLETED", result.ingestionStatus());
        assertEquals(2, result.chunkCount());

        verify(vectorRepository).deactivateActiveVersions("WARRANTY_POLICY");
        verify(vectorRepository).insertDocument(
                any(UUID.class), eq("WARRANTY_POLICY"), eq("Warranty Policy"), eq("POLICY"), eq("MARKDOWN"),
                eq(2), eq("PUBLIC"), eq("APPROVED"), eq("admin"), any(), isNull(), isNull(),
                eq("EXTRACTING"), eq("warranty-policy.md"), anyString(), eq((long) content.length), eq("admin")
        );
        verify(vectorRepository).insertChunks(any(UUID.class), argThat(chunks ->
                chunks.size() == 2
                        && "Warranty Policy".equals(chunks.get(0).sectionTitle())
                        && "Return Window".equals(chunks.get(1).sectionTitle())
                        && chunks.get(0).embedding() != null
        ));
    }

    @Test
    void ingestsPdfDocumentWithPageNumbers() throws Exception {
        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Standard Operating Procedure for Clutch Replacement");
                cs.endText();
            }
            doc.save(out);
            pdfBytes = out.toByteArray();
        }

        MockMultipartFile file = new MockMultipartFile(
                "file", "clutch-sop.pdf", "application/pdf", pdfBytes
        );

        when(vectorRepository.nextVersionForCode("CLUTCH_SOP")).thenReturn(1);
        when(embeddingService.isAvailable()).thenReturn(false);
        when(vectorRepository.findDocumentById(any(UUID.class))).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            return Optional.of(sampleDoc(id, "CLUTCH_SOP", "Clutch SOP", "SOP", "PDF", 1, "PENDING_APPROVAL", "COMPLETED", 1));
        });

        var result = ingestionService.ingestDocument(
                file,
                new DocumentUploadRequest(
                        null, "Clutch SOP", "SOP", "MANAGER", true, null, null
                ),
                "manager1",
                false
        );

        assertEquals("PENDING_APPROVAL", result.approvalStatus());
        verify(vectorRepository).insertChunks(any(UUID.class), argThat(chunks ->
                chunks.size() == 1
                        && Integer.valueOf(1).equals(chunks.get(0).pageNumber())
                        && chunks.get(0).chunkText().contains("Clutch Replacement")
        ));
    }

    @Test
    void controllerEnforcesRoleAndSupportsUploadApproveListAndDelete() throws Exception {
        Authentication cashierAuth = new UsernamePasswordAuthenticationToken(
                "cashier1", "n/a", List.of(new SimpleGrantedAuthority("ROLE_CASHIER"))
        );
        when(securityService.authenticate(cashierAuth))
                .thenReturn(new AiUser("cashier1", Set.of("ROLE_CASHIER")));

        MockMultipartFile file = new MockMultipartFile(
                "file", "faq.txt", "text/plain", "Store hours are 9 AM to 8 PM.".getBytes(StandardCharsets.UTF_8)
        );

        assertThrows(AccessDeniedException.class, () ->
                controller.upload(file, null, null, null, null, false, null, null, false, cashierAuth)
        );

        Authentication adminAuth = new UsernamePasswordAuthenticationToken(
                "admin1", "n/a", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
        when(securityService.authenticate(adminAuth))
                .thenReturn(new AiUser("admin1", Set.of("ROLE_ADMIN")));
        when(vectorRepository.nextVersionForCode("FAQ")).thenReturn(1);
        when(embeddingService.isAvailable()).thenReturn(false);

        UUID docId = UUID.randomUUID();
        when(vectorRepository.findDocumentById(any(UUID.class)))
                .thenReturn(Optional.of(sampleDoc(docId, "FAQ", "faq", "FAQ", "TEXT", 1, "APPROVED", "COMPLETED", 1)));

        var uploadRes = controller.upload(file, "FAQ", "Store FAQ", "FAQ", "PUBLIC", true, null, null, false, adminAuth);
        assertEquals(HttpStatus.CREATED, uploadRes.getStatusCode());
        assertNotNull(uploadRes.getBody());
        assertEquals("APPROVED", uploadRes.getBody().approvalStatus());

        when(vectorRepository.approveDocument(docId, "admin1")).thenReturn(1);
        var approveRes = controller.approve(docId, adminAuth);
        assertEquals(HttpStatus.OK, approveRes.getStatusCode());

        when(vectorRepository.deactivateDocument(docId)).thenReturn(1);
        var deleteRes = controller.deactivate(docId, adminAuth);
        assertEquals(HttpStatus.NO_CONTENT, deleteRes.getStatusCode());
    }

    @Test
    void ragServiceUsesHybridSearchWhenEmbeddingsAvailable() {
        UUID docId = UUID.randomUUID();
        when(embeddingService.isAvailable()).thenReturn(true);
        when(embeddingService.embed("What is the warranty period?")).thenReturn(Optional.of(new float[]{0.5f, 0.5f}));
        when(vectorRepository.searchHybrid(eq("What is the warranty period?"), any(float[].class), anySet(), eq(6), anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(List.of(new KnowledgeChunkRecord(
                        1L, docId, "WARRANTY_POLICY", "Warranty Policy", 1, "Coverage",
                        "Brake pads carry a 12-month warranty.", 1
                )));
        when(securityService.sanitizeEvidence(anyString())).thenAnswer(inv -> inv.getArgument(0));
        when(llmProvider.complete(eq("rag_answer"), anyString(), anyString(), any()))
                .thenReturn("Brake pads carry a 12-month warranty [D1].");

        RagAnswer answer = ragService.answer(
                "What is the warranty period?",
                "",
                Set.of("ROLE_ADMIN"),
                () -> false
        );

        assertTrue(answer.text().contains("12-month warranty"));
        assertEquals(1, answer.citations().size());
        assertEquals("WARRANTY_POLICY", answer.citations().get(0).documentCode());
    }

    private static KnowledgeDocumentRecord sampleDoc(
            UUID id, String code, String title, String type, String format,
            int version, String approvalStatus, String ingestionStatus, long chunks
    ) {
        return new KnowledgeDocumentRecord(
                id, code, title, type, format, version, "PUBLIC", true,
                approvalStatus, "admin", Instant.now(), null, null, null, null,
                ingestionStatus, null, null, null, "file.md", "abc", 100L,
                "admin", Instant.now(), Instant.now(), chunks
        );
    }
}
