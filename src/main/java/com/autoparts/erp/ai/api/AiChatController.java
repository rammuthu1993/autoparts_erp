package com.autoparts.erp.ai.api;

import com.autoparts.erp.ai.dto.ChatRequest;
import com.autoparts.erp.ai.dto.ChatResponse;
import com.autoparts.erp.ai.dto.CitationDto;
import com.autoparts.erp.ai.dto.ConversationDto;
import com.autoparts.erp.ai.dto.ConversationMessagesDto;
import com.autoparts.erp.ai.dto.MessageDto;
import com.autoparts.erp.ai.dto.MessageFeedbackRequest;
import com.autoparts.erp.ai.dto.TitleRequest;
import com.autoparts.erp.ai.model.AiUser;
import com.autoparts.erp.ai.model.ChatResult;
import com.autoparts.erp.ai.model.ConversationRecord;
import com.autoparts.erp.ai.security.AiSecurityService;
import com.autoparts.erp.ai.service.ChatService;
import com.autoparts.erp.common.dto.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

/**
 * REST API controller for the Autoparts ERP AI chatbot.
 */
@RestController
@Validated
@RequestMapping(value = "/api/v1/ai", produces = "application/json")
public class AiChatController {

	private final ChatService chatService;
	private final AiSecurityService security;
	private static final Logger log = LoggerFactory.getLogger(AiChatController.class);

	public AiChatController(ChatService chatService, AiSecurityService security) {
		this.chatService = chatService;
		this.security = security;
	}

	@PostMapping(value = "/chat", consumes = "application/json")
	public ResponseEntity<ChatResponse> chat(@Valid @RequestBody ChatRequest request,
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKeyHeader,
			Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		String idempotencyKey = (request.idempotencyKey() != null && !request.idempotencyKey().isBlank())
				? request.idempotencyKey()
				: idempotencyKeyHeader;

		ChatResult result = chatService.chat(request.conversationId(), request.message(), idempotencyKey,
				user);
		log.info("ai controller");
		List<CitationDto> citations = result.citations().stream().map(c -> new CitationDto(c.documentId(),
				c.documentCode(), c.title(), c.version(), c.sectionTitle(), c.pageNumber(), c.excerpt())).toList();
		log.info(result.response() + "reach contr, result");
		return ResponseEntity
				.ok(new ChatResponse(result.conversationId(), result.response(), result.timestamp(), citations));
	}

	@PostMapping(value = "/chat/stream", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter chatStream(@Valid @RequestBody ChatRequest request,
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKeyHeader,
			Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		String idempotencyKey = (request.idempotencyKey() != null && !request.idempotencyKey().isBlank())
				? request.idempotencyKey()
				: idempotencyKeyHeader;
		return chatService.streamChat(request.conversationId(), request.message(), idempotencyKey, user);
	}

	@GetMapping("/conversations")
	public ResponseEntity<List<ConversationDto>> listConversations(@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
			@RequestParam(defaultValue = "updatedAt") String sortBy,
			@RequestParam(defaultValue = "desc") String sortDir, Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		List<ConversationDto> list = chatService.listConversations(user.subject(), page, size, sortBy, sortDir).stream()
				.map(c -> new ConversationDto(c.id(), c.title(), c.createdAt(), c.updatedAt())).toList();
		return ResponseEntity.ok(list);
	}

	@GetMapping("/conversations/paged")
	public ResponseEntity<PageResponse<ConversationDto>> listConversationsPaged(
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
			@RequestParam(defaultValue = "updatedAt") String sortBy,
			@RequestParam(defaultValue = "desc") String sortDir, Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		List<ConversationDto> items = chatService.listConversations(user.subject(), page, size, sortBy, sortDir)
				.stream().map(c -> new ConversationDto(c.id(), c.title(), c.createdAt(), c.updatedAt())).toList();
		long total = chatService.countConversations(user.subject());
		int totalPages = (int) Math.ceil(total / (double) size);
		return ResponseEntity
				.ok(new PageResponse<>(items, page, size, total, totalPages, page == 0, page + 1 >= totalPages));
	}

	@GetMapping("/conversations/{id}/messages")
	public ResponseEntity<ConversationMessagesDto> messages(@PathVariable UUID id, Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		List<MessageDto> msgs = chatService.getMessages(id, user.subject()).stream()
				.map(m -> new MessageDto(
						m.id(),
						m.role(),
						m.content(),
						m.createdAt(),
						m.citations() == null ? List.of() : m.citations().stream()
								.map(c -> new CitationDto(c.documentId(), c.documentCode(), c.title(), c.version(),
										c.sectionTitle(), c.pageNumber(), c.excerpt()))
								.toList(),
						m.feedback()))
				.toList();
		String summary = chatService.getConversationSummary(id, user.subject());
		return ResponseEntity.ok(new ConversationMessagesDto(id, msgs, summary));
	}

	@PostMapping(value = "/conversations/{id}/messages/{messageId}/feedback", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Void> submitFeedback(
			@PathVariable UUID id,
			@PathVariable long messageId,
			@Valid @RequestBody MessageFeedbackRequest request,
			Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		chatService.submitFeedback(id, messageId, user.subject(), request.feedback());
		return ResponseEntity.noContent().build();
	}

	@PatchMapping(value = "/conversations/{id}/title", consumes = "application/json")
	public ResponseEntity<ConversationDto> rename(@PathVariable UUID id, @Valid @RequestBody TitleRequest request,
			Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		chatService.renameConversation(id, user.subject(), request.title());
		List<ConversationRecord> conversations = chatService.listConversations(user.subject(), 0, 100, "updatedAt", "desc");
		ConversationRecord updated = conversations.stream()
				.filter(c -> c.id().equals(id))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Conversation not found."));
		return ResponseEntity
				.ok(new ConversationDto(updated.id(), updated.title(), updated.createdAt(), updated.updatedAt()));
	}

	@DeleteMapping("/conversations/{id}")
	public ResponseEntity<Void> archive(@PathVariable UUID id, Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		chatService.archiveConversation(id, user.subject());
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/conversations/{id}/cancel")
	public ResponseEntity<Void> cancel(@PathVariable UUID id, Authentication authentication) {
		AiUser user = security.authenticate(authentication);
		chatService.cancel(id, user.subject());
		return ResponseEntity.noContent().build();
	}
}
