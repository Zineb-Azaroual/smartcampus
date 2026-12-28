package com.smartcampus.ai;

import com.smartcampus.ai.AiDtos.ChatRequest;
import com.smartcampus.ai.AiDtos.ChatResponse;
import com.smartcampus.ai.AiDtos.ConversationResponse;
import com.smartcampus.ai.intent.ChatIntent;
import com.smartcampus.ai.intent.ChatIntentDetector;
import com.smartcampus.ai.intent.ChatQueryParser;
import com.smartcampus.ai.intent.IntentDetectionResult;
import com.smartcampus.ai.intent.ParsedChatQuery;
import com.smartcampus.auth.CurrentUser;
import com.smartcampus.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** Owns the mapping between authenticated users and AI conversation IDs. */
@Service
public class AiChatService {

    private final AiServiceClient aiServiceClient;
    private final ChatIntentDetector intentDetector;
    private final ChatQueryParser queryParser;
    private final ChatContextBuilder contextBuilder;
    private final Map<UUID, Long> conversationOwners = new ConcurrentHashMap<>();

    public AiChatService(AiServiceClient aiServiceClient,
                         ChatIntentDetector intentDetector,
                         ChatQueryParser queryParser,
                         ChatContextBuilder contextBuilder) {
        this.aiServiceClient = aiServiceClient;
        this.intentDetector = intentDetector;
        this.queryParser = queryParser;
        this.contextBuilder = contextBuilder;
    }

    public ChatResponse chat(CurrentUser user, ChatRequest request) {
        UUID conversationId = request.conversationId();
        if (conversationId != null) {
            requireOwned(user, conversationId);
        }

        ChatContextResult routing = resolveReadOnlyContext(user, request.message());
        ChatResponse response;
        try {
            if (routing.hasDirectReply()) {
                response = aiServiceClient.chat(request.message(), conversationId,
                        null, routing.directReply());
            } else if (routing.context() != null) {
                response = aiServiceClient.chat(request.message(), conversationId,
                        routing.context(), null);
            } else {
                // Aucun contexte campus : appel LLM standard (compatibilité contrat existant).
                response = aiServiceClient.chat(request.message(), conversationId);
            }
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

    private ChatContextResult resolveReadOnlyContext(CurrentUser user, String message) {
        IntentDetectionResult detection = intentDetector.detect(message);
        if (detection.ambiguous()) {
            return ChatContextResult.reply(ambiguityReply(detection.candidates()));
        }
        ChatIntent intent = detection.intent();
        if (intent == ChatIntent.GENERAL_CHAT) {
            return ChatContextResult.none();
        }

        ParsedChatQuery query = queryParser.parse(message, intent);
        if (query.hasClarification()) {
            return ChatContextResult.reply(query.clarification());
        }

        return switch (intent) {
            case NEXT_COURSE -> contextBuilder.nextCourse(user);
            case ROOM_AVAILABILITY -> contextBuilder.roomAvailability(user, query);
            case EQUIPMENT_AVAILABILITY -> contextBuilder.equipmentAvailability(user, query);
            case MY_RESERVATIONS -> contextBuilder.myReservations(user);
            case MY_TIMETABLE -> contextBuilder.timetable(user, query);
            case GENERAL_CHAT -> ChatContextResult.none();
        };
    }

    private static String ambiguityReply(Set<ChatIntent> candidates) {
        String labels = candidates.stream()
                .map(AiChatService::intentLabel)
                .collect(Collectors.joining(" ou "));
        return "Votre demande peut concerner plusieurs sujets : " + labels
                + ". Merci de préciser votre question (par exemple en indiquant uniquement "
                + "des salles ou uniquement un équipement).";
    }

    private static String intentLabel(ChatIntent intent) {
        return switch (intent) {
            case ROOM_AVAILABILITY -> "la disponibilité des salles";
            case EQUIPMENT_AVAILABILITY -> "la disponibilité des équipements";
            case MY_RESERVATIONS -> "vos réservations";
            case MY_TIMETABLE -> "votre emploi du temps";
            case NEXT_COURSE -> "votre prochain cours";
            case GENERAL_CHAT -> "une question générale";
        };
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
