
package com.autoparts.erp.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request DTO for updating an AI conversation title.
 *
 * <p>The title is normalized by the application service before persistence.
 * Validation is applied at the API boundary.</p>
 */
public record AiConversationTitleRequest(

        @NotBlank(message = "Conversation title is required.")
        @Size(
                max = 200,
                message = "Conversation title must not exceed 200 characters."
        )
        String title

) {
}
