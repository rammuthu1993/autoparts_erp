package com.autoparts.erp.ai.api;

import com.autoparts.erp.ai.dto.CitationDto;
import com.autoparts.erp.ai.dto.DocumentUploadRequest;
import com.autoparts.erp.ai.dto.KnowledgeDocumentDto;
import com.autoparts.erp.ai.dto.RagQueryRequest;
import com.autoparts.erp.ai.dto.RagQueryResponse;
import com.autoparts.erp.ai.model.AiUser;
import com.autoparts.erp.ai.model.KnowledgeDocumentRecord;
import com.autoparts.erp.ai.model.RagAnswer;
import com.autoparts.erp.ai.rag.DocumentIngestionService;
import com.autoparts.erp.ai.rag.RagService;
import com.autoparts.erp.ai.security.AiSecurityService;
import com.autoparts.erp.common.dto.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * REST API for uploading, approving, listing, deactivating, and querying RAG
 * knowledge base documents.
 */
@RestController
@Validated
@RequestMapping(value = "/api/v1/ai/documents", produces = MediaType.APPLICATION_JSON_VALUE)
public class AiKnowledgeController {

	private final DocumentIngestionService ingestionService;
	private final RagService ragService;
	private final AiSecurityService security;

	public AiKnowledgeController(DocumentIngestionService ingestionService, RagService ragService,
			AiSecurityService security) {
		this.ingestionService = ingestionService;
		this.ragService = ragService;
		this.security = security;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<KnowledgeDocumentDto> upload(@RequestPart("file") MultipartFile file,
			@RequestParam(value = "documentCode", required = false) String documentCode,
			@RequestParam(value = "title", required = false) String title,
			@RequestParam(value = "documentType", required = false) String documentType,
			@RequestParam(value = "requiredRole", required = false) String requiredRole,
			@RequestParam(value = "autoApprove", required = false, defaultValue = "false") boolean autoApprove,
			@RequestParam(value = "effectiveFrom", required = false) Instant effectiveFrom,
			@RequestParam(value = "effectiveUntil", required = false) Instant effectiveUntil,
			@RequestParam(value = "async", required = false, defaultValue = "false") boolean async,
			Authentication authentication) throws IOException {
		AiUser user = requireDocumentManager(authentication);
		boolean isAdmin = user.authorities().contains("ROLE_ADMIN");

		DocumentUploadRequest request = new DocumentUploadRequest(
				documentCode, title, documentType, requiredRole, autoApprove, effectiveFrom, effectiveUntil);

		if (async) {
			KnowledgeDocumentRecord accepted = ingestionService.ingestDocumentAsync(file, request, user.subject(), isAdmin);
			return ResponseEntity.status(HttpStatus.ACCEPTED).body(toDto(accepted));
		}

		KnowledgeDocumentRecord created = ingestionService.ingestDocument(file, request,
				user.subject(), isAdmin);
		return ResponseEntity.status(HttpStatus.CREATED).body(toDto(created));
	}

	@GetMapping
	public ResponseEntity<PageResponse<KnowledgeDocumentDto>> list(@RequestParam(required = false) String documentType,
			@RequestParam(required = false) String approvalStatus, @RequestParam(required = false) Boolean activeOnly,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size, Authentication authentication) {
		requireDocumentManager(authentication);
		List<KnowledgeDocumentDto> items = ingestionService
				.listDocuments(documentType, approvalStatus, activeOnly, page, size).stream()
				.map(AiKnowledgeController::toDto).toList();
		long total = ingestionService.countDocuments(documentType, approvalStatus, activeOnly);
		int totalPages = (int) Math.ceil(total / (double) size);
		return ResponseEntity.ok(new PageResponse<>(items, page, size, total, totalPages, page == 0,
				totalPages == 0 || page + 1 >= totalPages));
	}

	@GetMapping("/{id}")
	public ResponseEntity<KnowledgeDocumentDto> get(@PathVariable UUID id, Authentication authentication) {
		requireDocumentManager(authentication);
		return ingestionService.findDocument(id).map(doc -> ResponseEntity.ok(toDto(doc)))
				.orElseGet(() -> ResponseEntity.notFound().build());
	}

	@PostMapping("/{id}/approve")
	public ResponseEntity<KnowledgeDocumentDto> approve(@PathVariable UUID id, Authentication authentication) {
		AiUser user = requireDocumentManager(authentication);
		return ingestionService.approveDocument(id, user.subject()).map(doc -> ResponseEntity.ok(toDto(doc)))
				.orElseGet(() -> ResponseEntity.notFound().build());
	}

	@PostMapping("/{id}/reject")
	public ResponseEntity<KnowledgeDocumentDto> reject(@PathVariable UUID id, Authentication authentication) {
		AiUser user = requireDocumentManager(authentication);
		return ingestionService.rejectDocument(id, user.subject()).map(doc -> ResponseEntity.ok(toDto(doc)))
				.orElseGet(() -> ResponseEntity.notFound().build());
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> deactivate(@PathVariable UUID id, Authentication authentication) {
		requireDocumentManager(authentication);
		boolean deleted = ingestionService.deactivateDocument(id);
		return deleted ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
	}

	@PostMapping(value = "/query", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<RagQueryResponse> query(@Valid @RequestBody RagQueryRequest request,
			Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		RagAnswer answer = ragService.answer(request.question(), "", user.authorities(), () -> false);
		List<CitationDto> citations = answer.citations().stream()
				.map(c -> new CitationDto(c.documentId(), c.documentCode(), c.title(), c.version(),
						c.sectionTitle(), c.pageNumber(), c.excerpt()))
				.toList();
		return ResponseEntity.ok(new RagQueryResponse(answer.text(), citations));
	}

	private AiUser requireDocumentManager(Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		boolean allowed = user.authorities().contains("ROLE_ADMIN") || user.authorities().contains("ROLE_MANAGER");
		if (!allowed) {
			throw new AccessDeniedException("Admin or Manager role is required to manage RAG knowledge documents.");
		}
		return user;
	}

	private static KnowledgeDocumentDto toDto(KnowledgeDocumentRecord doc) {
		return new KnowledgeDocumentDto(doc.id(), doc.documentCode(), doc.title(), doc.documentType(),
				doc.contentFormat(), doc.version(), doc.requiredRole(), doc.active(), doc.approvalStatus(),
				doc.approvedBy(), doc.approvedAt(), doc.rejectedBy(), doc.rejectedAt(), doc.effectiveFrom(),
				doc.effectiveUntil(), doc.ingestionStatus(), doc.ingestionError(), doc.embeddingModel(),
				doc.embeddingDimensions(), doc.fileName(), doc.fileHashSha256(), doc.fileSizeBytes(), doc.chunkCount(),
				doc.createdBy(), doc.createdAt(), doc.updatedAt());
	}
}
