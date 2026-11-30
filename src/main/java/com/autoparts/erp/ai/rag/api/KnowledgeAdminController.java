package com.autoparts.erp.ai.rag.api;

import com.autoparts.erp.ai.rag.application.KnowledgeIngestionService;
import com.autoparts.erp.ai.rag.persistence.KnowledgeRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api/v1/ai/knowledge")
public class KnowledgeAdminController {

    private final KnowledgeIngestionService ingestionService;
    private final KnowledgeRepository knowledgeRepository;

    public KnowledgeAdminController(
            KnowledgeIngestionService ingestionService,
            KnowledgeRepository knowledgeRepository
    ) {
        this.ingestionService = ingestionService;
        this.knowledgeRepository = knowledgeRepository;
    }

    @PostMapping(
            value = "/documents",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<KnowledgeIngestionResponse> ingest(
            @RequestParam
            @NotBlank
            @Size(max = 100)
            @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._-]*")
            String documentCode,
            @RequestParam @NotBlank @Size(max = 250) String title,
            @RequestParam(defaultValue = "SOP") String documentType,
            @RequestParam(defaultValue = "PUBLIC") String requiredRole,
            @RequestPart("file") MultipartFile file,
            Authentication authentication
    ) {
        String actor = requireActor(authentication);
        UUID documentId = ingestionService.ingest(
                documentCode, title, documentType, requiredRole, file, actor
        );

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(
                new KnowledgeIngestionResponse(
                        documentId,
                        "PENDING_APPROVAL",
                        "Document uploaded for human approval. It is not searchable until approved."
                )
        );
    }

    @PostMapping("/documents/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> approve(
            @PathVariable UUID id,
            Authentication authentication
    ) {
        knowledgeRepository.approve(id, requireActor(authentication));
        return ResponseEntity.noContent().build();
    }

    private static String requireActor(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null
                || authentication.getName().isBlank()) {
            throw new IllegalStateException("Authenticated actor is required");
        }
        return authentication.getName();
    }

    public record KnowledgeIngestionResponse(
            UUID documentId,
            String approvalStatus,
            String message
    ) {
    }
}
