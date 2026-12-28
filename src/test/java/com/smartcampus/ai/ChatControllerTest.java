package com.smartcampus.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcampus.ai.AiDtos.ChatResponse;
import com.smartcampus.ai.AiDtos.ConversationMessage;
import com.smartcampus.ai.AiDtos.ConversationResponse;
import com.smartcampus.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ChatControllerTest {

    private static final String PASSWORD = "Campus2026!";
    private static final String ETUDIANT = "etudiant@smartcampus.ma";
    private static final String ETUDIANT2 = "etudiant2@smartcampus.ma";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AiServiceClient aiServiceClient;

    @Test
    void allGatewayRoutesRequireAuthentication() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Bonjour\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/conversations"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/conversations/" + id))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/conversations/" + id))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(aiServiceClient);
    }

    @Test
    void createConversationForwardsAndReturnsCreatedConversation() throws Exception {
        UUID id = UUID.randomUUID();
        when(aiServiceClient.createConversation())
                .thenReturn(new ConversationResponse(id, List.of(), 0));
        String token = token(ETUDIANT);

        mockMvc.perform(post("/api/conversations")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.conversation_id").value(id.toString()))
                .andExpect(jsonPath("$.messages").isArray())
                .andExpect(jsonPath("$.message_count").value(0));

        verify(aiServiceClient).createConversation();
    }

    @Test
    void chatWithoutConversationIdCreatesAndClaimsConversation() throws Exception {
        UUID id = UUID.randomUUID();
        when(aiServiceClient.chat("Bonjour", null))
                .thenReturn(new ChatResponse("Salut", "gemini-helium", id));
        when(aiServiceClient.getConversation(id))
                .thenReturn(new ConversationResponse(id, List.of(
                        new ConversationMessage("user", "Bonjour"),
                        new ConversationMessage("assistant", "Salut")), 2));
        String token = token(ETUDIANT);

        mockMvc.perform(post("/api/chat")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Bonjour\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Salut"))
                .andExpect(jsonPath("$.model").value("gemini-helium"))
                .andExpect(jsonPath("$.conversation_id").value(id.toString()));

        mockMvc.perform(get("/api/conversations/" + id)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation_id").value(id.toString()))
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andExpect(jsonPath("$.messages[1].content").value("Salut"))
                .andExpect(jsonPath("$.message_count").value(2));

        verify(aiServiceClient).chat("Bonjour", null);
        verify(aiServiceClient).getConversation(id);
    }

    @Test
    void chatForwardsExistingConversationIdAndMessage() throws Exception {
        UUID id = UUID.randomUUID();
        when(aiServiceClient.createConversation())
                .thenReturn(new ConversationResponse(id, List.of(), 0));
        when(aiServiceClient.chat("Suite", id))
                .thenReturn(new ChatResponse("Réponse", "gemini-helium", id));
        String token = token(ETUDIANT);
        createConversation(token);

        mockMvc.perform(post("/api/chat")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Suite\",\"conversation_id\":\"%s\"}".formatted(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Réponse"))
                .andExpect(jsonPath("$.conversation_id").value(id.toString()));

        verify(aiServiceClient).chat("Suite", id);
    }

    @Test
    void userCannotReadChatWithOrDeleteAnotherUsersConversation() throws Exception {
        UUID id = UUID.randomUUID();
        when(aiServiceClient.createConversation())
                .thenReturn(new ConversationResponse(id, List.of(), 0));
        String owner = token(ETUDIANT);
        String other = token(ETUDIANT2);
        createConversation(owner);

        mockMvc.perform(post("/api/chat")
                        .header("Authorization", bearer(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Vol\",\"conversation_id\":\"%s\"}".formatted(id)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Conversation introuvable."));
        mockMvc.perform(get("/api/conversations/" + id)
                        .header("Authorization", bearer(other)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/conversations/" + id)
                        .header("Authorization", bearer(other)))
                .andExpect(status().isNotFound());

        verify(aiServiceClient, never()).chat(any(), any());
        verify(aiServiceClient, never()).getConversation(any());
        verify(aiServiceClient, never()).deleteConversation(any());
    }

    @Test
    void unknownConversationIsNotFoundWithoutCallingAi() throws Exception {
        UUID id = UUID.randomUUID();
        String token = token(ETUDIANT);

        mockMvc.perform(get("/api/conversations/" + id)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/conversations/" + id)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());

        verifyNoInteractions(aiServiceClient);
    }

    @Test
    void deleteRemovesOwnershipAndReturnsNoContent() throws Exception {
        UUID id = UUID.randomUUID();
        when(aiServiceClient.createConversation())
                .thenReturn(new ConversationResponse(id, List.of(), 0));
        String token = token(ETUDIANT);
        createConversation(token);

        mockMvc.perform(delete("/api/conversations/" + id)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/conversations/" + id)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());

        verify(aiServiceClient).deleteConversation(id);
        verify(aiServiceClient, never()).getConversation(id);
    }

    @Test
    void upstreamNotFoundClearsStaleOwnership() throws Exception {
        UUID id = UUID.randomUUID();
        when(aiServiceClient.createConversation())
                .thenReturn(new ConversationResponse(id, List.of(), 0));
        when(aiServiceClient.getConversation(id))
                .thenThrow(ApiException.notFound("Conversation introuvable."));
        String token = token(ETUDIANT);
        createConversation(token);

        mockMvc.perform(get("/api/conversations/" + id)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/conversations/" + id)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());

        verify(aiServiceClient, times(1)).getConversation(id);
    }

    @Test
    void rejectsInvalidChatPayloadsWithoutCallingAi() throws Exception {
        String token = token(ETUDIANT);

        mockMvc.perform(post("/api/chat")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/chat")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"%s\"}".formatted("a".repeat(4001))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/chat")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Bonjour\",\"conversation_id\":\"not-a-uuid\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(aiServiceClient);
    }

    @Test
    void mapsUpstreamUnavailableAndTimeoutToGatewayErrors() throws Exception {
        when(aiServiceClient.createConversation())
                .thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Le service IA est momentanément indisponible."));
        when(aiServiceClient.chat(eq("Bonjour"), any()))
                .thenThrow(new ApiException(HttpStatus.GATEWAY_TIMEOUT,
                        "Le service IA n'a pas répondu à temps. Réessayez dans un instant."));
        String token = token(ETUDIANT);

        mockMvc.perform(post("/api/conversations")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").isNotEmpty());
        mockMvc.perform(post("/api/chat")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Bonjour\"}"))
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    void rejectsInconsistentConversationIdFromAi() throws Exception {
        UUID ownedId = UUID.randomUUID();
        UUID returnedId = UUID.randomUUID();
        when(aiServiceClient.createConversation())
                .thenReturn(new ConversationResponse(ownedId, List.of(), 0));
        when(aiServiceClient.chat("Suite", ownedId))
                .thenReturn(new ChatResponse("Réponse", "gemini-helium", returnedId));
        String token = token(ETUDIANT);
        createConversation(token);

        mockMvc.perform(post("/api/chat")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Suite\",\"conversation_id\":\"%s\"}".formatted(ownedId)))
                .andExpect(status().isBadGateway());
    }

    private void createConversation(String token) throws Exception {
        mockMvc.perform(post("/api/conversations")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isCreated());
    }

    private String token(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/login")
                        .param("email", email)
                        .param("password", PASSWORD))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return body.get("token").asText();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
