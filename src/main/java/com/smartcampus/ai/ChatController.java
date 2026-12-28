package com.smartcampus.ai;

import com.smartcampus.ai.AiDtos.ChatRequest;
import com.smartcampus.ai.AiDtos.ChatResponse;
import com.smartcampus.ai.AiDtos.ConversationResponse;
import com.smartcampus.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Frontend-facing gateway endpoints for the AI assistant. */
@RestController
@RequestMapping("/api")
public class ChatController {

    private final AiChatService aiChatService;

    public ChatController(AiChatService aiChatService) {
        this.aiChatService = aiChatService;
    }

    @PostMapping("/chat")
    public ChatResponse chat(CurrentUser user, @Valid @RequestBody ChatRequest request) {
        return aiChatService.chat(user, request);
    }

    @PostMapping("/conversations")
    public ResponseEntity<ConversationResponse> createConversation(CurrentUser user) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(aiChatService.createConversation(user));
    }

    @GetMapping("/conversations/{conversationId}")
    public ConversationResponse getConversation(
            CurrentUser user, @PathVariable UUID conversationId) {
        return aiChatService.getConversation(user, conversationId);
    }

    @DeleteMapping("/conversations/{conversationId}")
    public ResponseEntity<Void> deleteConversation(
            CurrentUser user, @PathVariable UUID conversationId) {
        aiChatService.deleteConversation(user, conversationId);
        return ResponseEntity.noContent().build();
    }
}
