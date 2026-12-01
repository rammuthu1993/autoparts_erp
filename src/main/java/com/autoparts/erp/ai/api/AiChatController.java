package com.autoparts.erp.ai.api;

import com.autoparts.erp.ai.rag.RagService;
import com.autoparts.erp.ai.repository.ConversationRepository;
import com.autoparts.erp.ai.repository.MessageRepository;
import com.autoparts.erp.ai.security.AiSecurityService;
import com.autoparts.erp.ai.service.ChatService;
import com.autoparts.erp.common.dto.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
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

    public AiChatController(ChatService chatService, AiSecurityService security) {
        this.chatService = chatService;
        this.security = security;
    }

    @PostMapping(value = "/chat", consumes = "application/json")
    public ResponseEntity<ChatResponse> chat(
            @Valid @RequestBody ChatRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKeyHeader,
            Authentication authentication
    ) {
        AiSecurityService.AiUser user = security.authenticate(authentication);
        String idempotencyKey = (request.idempotencyKey() != null && !request.idempotencyKey().isBlank())
                ? request.idempotencyKey()
                : idempotencyKeyHeader;

        ChatService.ChatResult result = chatService.chat(request.conversationId(), request.message(), idempotencyKey, user);
        List<CitationDto> citations = result.citations().stream()
                .map(c -> new CitationDto(c.documentId(), c.documentCode(), c.title(), c.version(), c.sectionTitle(), c.pageNumber(), c.excerpt()))
                .toList();
        return ResponseEntity.ok(new ChatResponse(result.conversationId(), result.response(), result.timestamp(), citations));
    }

    @GetMapping("/conversations")
    public ResponseEntity<List<ConversationDto>> listConversations(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "updatedAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir,
            Authentication authentication
    ) {
        AiSecurityService.AiUser user = security.authenticate(authentication);
        List<ConversationDto> list = chatService.listConversations(user.subject(), page, size, sortBy, sortDir).stream()
                .map(c -> new ConversationDto(c.id(), c.title(), c.createdAt(), c.updatedAt()))
                .toList();
        return ResponseEntity.ok(list);
    }

    @GetMapping("/conversations/paged")
    public ResponseEntity<PageResponse<ConversationDto>> listConversationsPaged(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "updatedAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir,
            Authentication authentication
    ) {
        AiSecurityService.AiUser user = security.authenticate(authentication);
        List<ConversationDto> items = chatService.listConversations(user.subject(), page, size, sortBy, sortDir).stream()
                .map(c -> new ConversationDto(c.id(), c.title(), c.createdAt(), c.updatedAt()))
                .toList();
        long total = chatService.countConversations(user.subject());
        int totalPages = (int) Math.ceil(total / (double) size);
        return ResponseEntity.ok(new PageResponse<>(
                items,
                page,
                size,
                total,
                totalPages,
                page == 0,
                page + 1 >= totalPages
        ));
    }

    @GetMapping("/conversations/{id}/messages")
    public ResponseEntity<ConversationMessagesDto> messages(
            @PathVariable UUID id,
            Authentication authentication
    ) {
        AiSecurityService.AiUser user = security.authenticate(authentication);
        List<MessageDto> msgs = chatService.getMessages(id, user.subject()).stream()
                .map(m -> new MessageDto(m.id(), m.role(), m.content(), m.createdAt(), List.of()))
                .toList();
        return ResponseEntity.ok(new ConversationMessagesDto(id, msgs, null));
    }

    @PatchMapping(value = "/conversations/{id}/title", consumes = "application/json")
    public ResponseEntity<ConversationDto> rename(
            @PathVariable UUID id,
            @Valid @RequestBody TitleRequest request,
            Authentication authentication
    ) {
        AiSecurityService.AiUser user = security.authenticate(authentication);
        chatService.renameConversation(id, user.subject(), request.title());
        ConversationRepository.ConversationRecord updated = chatService.listConversations(user.subject(), 0, 100, "updatedAt", "desc")
                .stream()
                .filter(c -> c.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Conversation not found."));
        return ResponseEntity.ok(new ConversationDto(updated.id(), updated.title(), updated.createdAt(), updated.updatedAt()));
    }

    @DeleteMapping("/conversations/{id}")
    public ResponseEntity<Void> archive(@PathVariable UUID id, Authentication authentication) {
        AiSecurityService.AiUser user = security.authenticate(authentication);
        chatService.archiveConversation(id, user.subject());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/conversations/{id}/cancel")
    public ResponseEntity<Void> cancel(@PathVariable UUID id, Authentication authentication) {
        AiSecurityService.AiUser user = security.authenticate(authentication);
        chatService.cancel(id, user.subject());
        return ResponseEntity.noContent().build();
    }

    public record ChatRequest(
            UUID conversationId,
            @NotBlank @Size(max = 8000) String message,
            @Size(max = 128) String idempotencyKey
    ) {
    }

    public record CitationDto(
            UUID documentId,
            String documentCode,
            String title,
            int version,
            String sectionTitle,
            Integer pageNumber,
            String excerpt
    ) {
    }

    public record ChatResponse(
            UUID conversationId,
            String response,
            Instant timestamp,
            List<CitationDto> citations
    ) {
    }

    public record ConversationDto(UUID id, String title, Instant createdAt, Instant updatedAt) {
    }

    public record MessageDto(long id, String role, String content, Instant createdAt, List<CitationDto> citations) {
    }

    public record ConversationMessagesDto(UUID conversationId, List<MessageDto> messages, String conversationSummary) {
    }

    public record TitleRequest(@NotBlank @Size(max = 200) String title) {
    }
}
