package com.smartcampus.ai;

import com.smartcampus.ai.AiDtos.ChatRequest;
import com.smartcampus.ai.AiDtos.ChatResponse;
import com.smartcampus.ai.AiDtos.ConversationResponse;
import com.smartcampus.auth.CurrentUser;
import com.smartcampus.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Owns the mapping between authenticated users and AI conversation IDs. */
@Service
public class AiChatService {

    private final AiServiceClient aiServiceClient;
    private final Map<UUID, Long> conversationOwners = new ConcurrentHashMap<>();

    public AiChatService(AiServiceClient aiServiceClient) {
        this.aiServiceClient = aiServiceClient;
    }

    public ChatResponse chat(CurrentUser user, ChatRequest request) {
        UUID conversationId = request.conversationId();
        if (conversationId != null) {
            requireOwned(user, conversationId);
        }

        ChatResponse response;
        try {
            response = aiServiceClient.chat(request.message(), conversationId);
        } catch (ApiException e) {
            if (conversationId != null && e.status() == HttpStatus.NOT_FOUND) {
                conversationOwners.remove(conversationId, user.id());
            }
            throw e;
        }

        if (conversationId != null) {
            if (!conversationId.equals(response.conversationId())) {
                throw new ApiException(HttpStatus.BAD_GATEWAY,
                        "Le service IA a renvoyé une réponse incohérente.");
            }
        } else {
            claimNewConversation(user, response.conversationId());
        }
        return response;
    }

    public ConversationResponse createConversation(CurrentUser user) {
        ConversationResponse response = aiServiceClient.createConversation();
        claimNewConversation(user, response.conversationId());
        return response;
    }

    public ConversationResponse getConversation(CurrentUser user, UUID conversationId) {
        requireOwned(user, conversationId);
        try {
            return aiServiceClient.getConversation(conversationId);
        } catch (ApiException e) {
            if (e.status() == HttpStatus.NOT_FOUND) {
                conversationOwners.remove(conversationId, user.id());
            }
            throw e;
        }
    }

    public void deleteConversation(CurrentUser user, UUID conversationId) {
        requireOwned(user, conversationId);
        try {
            aiServiceClient.deleteConversation(conversationId);
        } catch (ApiException e) {
            if (e.status() == HttpStatus.NOT_FOUND) {
                conversationOwners.remove(conversationId, user.id());
            }
            throw e;
        }
        conversationOwners.remove(conversationId, user.id());
    }

    private void requireOwned(CurrentUser user, UUID conversationId) {
        if (!Objects.equals(conversationOwners.get(conversationId), user.id())) {
            throw ApiException.notFound("Conversation introuvable.");
        }
    }

    private void claimNewConversation(CurrentUser user, UUID conversationId) {
        if (conversationId == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Le service IA a renvoyé une réponse invalide.");
        }
        Long existingOwner = conversationOwners.putIfAbsent(conversationId, user.id());
        if (existingOwner != null && !existingOwner.equals(user.id())) {
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Le service IA a renvoyé une réponse incohérente.");
        }
    }
}
