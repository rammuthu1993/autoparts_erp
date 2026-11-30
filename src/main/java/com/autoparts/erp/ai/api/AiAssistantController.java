
package com.autoparts.erp.ai.api;

import com.autoparts.erp.ai.application.ChatApplicationService;
import com.autoparts.erp.ai.dto.AiChatRequest;
import com.autoparts.erp.ai.dto.AiChatResponse;
import com.autoparts.erp.ai.dto.AiConversationMessagesResponse;
import com.autoparts.erp.ai.dto.AiConversationResponse;
import com.autoparts.erp.ai.dto.AiConversationTitleRequest;
import com.autoparts.erp.ai.security.AiUserContextFactory;
import com.autoparts.erp.common.dto.PageResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@Validated
@RequestMapping(
    value = "/api/v1/ai",
    produces = "application/json"
)
public class AiAssistantController {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    private static final String DEFAULT_SORT_BY = "updatedAt";
    private static final String DEFAULT_SORT_DIRECTION = "desc";

    private final ChatApplicationService chatApplicationService;
    private final AiUserContextFactory aiUserContextFactory;

    public AiAssistantController(
            ChatApplicationService chatApplicationService,
            AiUserContextFactory aiUserContextFactory
    ) {
        this.chatApplicationService = chatApplicationService;
        this.aiUserContextFactory = aiUserContextFactory;
    }

    /**
     * Submit a message to the AI assistant.
     */
    @PostMapping(
        value = "/chat",
        consumes = "application/json"
    )
    public ResponseEntity<AiChatResponse> chat(
            @Valid @RequestBody AiChatRequest request,
            Authentication authentication
    ) {
        var userContext = aiUserContextFactory.from(authentication);

        AiChatResponse response =
                chatApplicationService.chat(request, userContext);

        return ResponseEntity.ok(response);
    }

    /**
     * Retrieve the authenticated user's conversations.
     */
    @GetMapping("/conversations")
    public ResponseEntity<List<AiConversationResponse>> getConversations(
            Authentication authentication
    ) {
        var userContext = aiUserContextFactory.from(authentication);

        return ResponseEntity.ok(
                chatApplicationService.conversations(userContext)
        );
    }

    /**
     * Retrieve conversations using pagination and sorting.
     */
    @GetMapping("/conversations/paged")
    public ResponseEntity<PageResponse<AiConversationResponse>> getPagedConversations(
            @RequestParam(defaultValue = "0")
            @Min(0) int page,

            @RequestParam(defaultValue = "20")
            @Min(1)
            @Max(MAX_PAGE_SIZE) int size,

            @RequestParam(defaultValue = DEFAULT_SORT_BY)
            String sortBy,

            @RequestParam(defaultValue = DEFAULT_SORT_DIRECTION)
            String sortDir,

            Authentication authentication
    ) {
        var userContext = aiUserContextFactory.from(authentication);

        String normalizedSortDirection =
                normalizeSortDirection(sortDir);

        return ResponseEntity.ok(
                chatApplicationService.conversations(
                        userContext,
                        page,
                        size,
                        sortBy,
                        normalizedSortDirection
                )
        );
    }

    /**
     * Retrieve messages belonging to a conversation.
     */
    @GetMapping("/conversations/{id}/messages")
    public ResponseEntity<AiConversationMessagesResponse> getMessages(
            @PathVariable UUID id,
            Authentication authentication
    ) {
        var userContext = aiUserContextFactory.from(authentication);

        return ResponseEntity.ok(
                chatApplicationService.messages(id, userContext)
        );
    }

    /**
     * Rename a conversation.
     */
    @PatchMapping(
        value = "/conversations/{id}/title",
        consumes = "application/json"
    )
    public ResponseEntity<AiConversationResponse> renameConversation(
            @PathVariable UUID id,
            @Valid @RequestBody AiConversationTitleRequest request,
            Authentication authentication
    ) {
        var userContext = aiUserContextFactory.from(authentication);

        return ResponseEntity.ok(
                chatApplicationService.rename(
                        id,
                        request.title(),
                        userContext
                )
        );
    }

    /**
     * Archive a conversation.
     */
    @DeleteMapping("/conversations/{id}")
    public ResponseEntity<Void> archiveConversation(
            @PathVariable UUID id,
            Authentication authentication
    ) {
        var userContext = aiUserContextFactory.from(authentication);

        chatApplicationService.archive(id, userContext);

        return ResponseEntity.noContent().build();
    }

    /**
     * Request cancellation of an active conversation execution.
     */
    @PostMapping("/conversations/{id}/cancel")
    public ResponseEntity<Void> cancelConversation(
            @PathVariable UUID id,
            Authentication authentication
    ) {
        var userContext = aiUserContextFactory.from(authentication);

        boolean cancellationAccepted =
                chatApplicationService.cancel(id, userContext);

        if (!cancellationAccepted) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }

        return ResponseEntity.accepted().build();
    }

    private String normalizeSortDirection(String sortDirection) {
        if ("asc".equalsIgnoreCase(sortDirection)) {
            return "asc";
        }

        if ("desc".equalsIgnoreCase(sortDirection)) {
            return "desc";
        }

        throw new IllegalArgumentException(
                "sortDir must be either 'asc' or 'desc'"
        );
    }
}
