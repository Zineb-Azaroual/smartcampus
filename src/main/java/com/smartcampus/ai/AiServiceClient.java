package com.smartcampus.ai;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.smartcampus.ai.AiContextDtos.ChatContext;
import com.smartcampus.ai.AiDtos.ChatResponse;
import com.smartcampus.ai.AiDtos.ConversationResponse;
import com.smartcampus.common.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Thin HTTP client for the internal FastAPI AI service.
 * Only safe, user-facing messages are exposed to callers; provider details stay inside the AI service.
 */
public class AiServiceClient {

    private static final Logger log = LoggerFactory.getLogger(AiServiceClient.class);

    private final RestClient restClient;

    public AiServiceClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public ChatResponse chat(String message, UUID conversationId) {
        return chat(message, conversationId, null, null);
    }

    public ChatResponse chat(String message, UUID conversationId,
                             ChatContext context, String directReply) {
        if (context != null && directReply != null) {
            throw new IllegalArgumentException(
                    "context and directReply are mutually exclusive.");
        }
        AiChatRequest request = new AiChatRequest(
                message,
                conversationId == null ? null : conversationId.toString(),
                context,
                directReply);
        ChatResponse response = call("chat", () -> restClient.post()
                .uri("/api/v1/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(ChatResponse.class));

        if (response == null
                || response.reply() == null
                || response.model() == null
                || response.model().isBlank()
                || response.conversationId() == null) {
            throw invalidResponse();
        }
        return response;
    }

    public ConversationResponse createConversation() {
        ConversationResponse response = call("create conversation", () -> restClient.post()
                .uri("/api/v1/conversations")
                .retrieve()
                .body(ConversationResponse.class));
        return validateConversation(response);
    }

    public ConversationResponse getConversation(UUID conversationId) {
        ConversationResponse response = call("get conversation", () -> restClient.get()
                .uri("/api/v1/conversations/{id}", conversationId.toString())
                .retrieve()
                .body(ConversationResponse.class));
        return validateConversation(response);
    }

    public void deleteConversation(UUID conversationId) {
        call("delete conversation", () -> restClient.delete()
                .uri("/api/v1/conversations/{id}", conversationId.toString())
                .retrieve()
                .toBodilessEntity());
    }

    private ConversationResponse validateConversation(ConversationResponse response) {
        if (response == null
                || response.conversationId() == null
                || response.messages() == null
                || response.messageCount() == null
                || response.messages().stream().anyMatch(m ->
                        m == null || m.role() == null || m.content() == null)) {
            throw invalidResponse();
        }
        return response;
    }

    private <T> T call(String operation, Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            throw mapResponse(e, operation);
        } catch (ResourceAccessException e) {
            if (isTimeout(e)) {
                log.warn("AI service {} timed out", operation);
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT,
                        "Le service IA n'a pas répondu à temps. Réessayez dans un instant.");
            }
            log.warn("AI service {} unavailable: {}", operation, e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Le service IA est momentanément indisponible.");
        } catch (RestClientException e) {
            log.warn("AI service {} returned an unusable response: {}", operation, e.getClass().getSimpleName());
            throw invalidResponse();
        }
    }

    private ApiException mapResponse(RestClientResponseException e, String operation) {
        int status = e.getStatusCode().value();
        log.warn("AI service {} failed with HTTP status {}", operation, status);
        if (status == 404) {
            return ApiException.notFound("Conversation introuvable.");
        }
        if (status == 429) {
            return new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Le service IA est temporairement limité. Réessayez dans quelques instants.");
        }
        if (status == 400 || status == 422) {
            return ApiException.badRequest("Demande invalide pour le service IA.");
        }
        if (status == 503) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Le service IA est momentanément indisponible.");
        }
        if (status == 504) {
            return new ApiException(HttpStatus.GATEWAY_TIMEOUT,
                    "Le service IA n'a pas répondu à temps. Réessayez dans un instant.");
        }
        if (status >= 500) {
            return new ApiException(HttpStatus.BAD_GATEWAY,
                    "Le service IA a rencontré une erreur. Réessayez dans un instant.");
        }
        return new ApiException(HttpStatus.BAD_GATEWAY,
                "Le service IA n'a pas pu traiter la demande.");
    }

    private static ApiException invalidResponse() {
        return new ApiException(HttpStatus.BAD_GATEWAY,
                "Le service IA a renvoyé une réponse invalide.");
    }

    private static boolean isTimeout(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof SocketTimeoutException
                    || current instanceof HttpTimeoutException
                    || current instanceof TimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private record AiChatRequest(
            String message,
            @JsonProperty("conversation_id") String conversationId,
            @JsonInclude(JsonInclude.Include.NON_NULL) ChatContext context,
            @JsonProperty("direct_reply")
            @JsonInclude(JsonInclude.Include.NON_NULL) String directReply) {
    }
}
