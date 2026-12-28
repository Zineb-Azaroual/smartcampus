package com.smartcampus.ai;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** Request and response bodies for the Spring Boot to AI service gateway. */
public final class AiDtos {

    private AiDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChatRequest(
            @NotBlank(message = "Le message est obligatoire.")
            @Size(max = 4000, message = "Le message ne doit pas dépasser 4000 caractères.")
            String message,
            @JsonProperty("conversation_id")
            @JsonAlias("conversationId") UUID conversationId) {
    }

    public record ChatResponse(
            String reply,
            String model,
            @JsonProperty("conversation_id") UUID conversationId) {
    }

    public record ConversationMessage(String role, String content) {
    }

    public record ConversationResponse(
            @JsonProperty("conversation_id") UUID conversationId,
            List<ConversationMessage> messages,
            @JsonProperty("message_count") Integer messageCount) {
    }
}
