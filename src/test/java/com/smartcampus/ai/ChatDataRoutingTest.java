package com.smartcampus.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcampus.ai.AiContextDtos.ChatContext;
import com.smartcampus.ai.AiContextDtos.EquipmentAvailabilityData;
import com.smartcampus.ai.AiContextDtos.MyReservationsData;
import com.smartcampus.ai.AiContextDtos.RoomAvailabilityData;
import com.smartcampus.ai.AiContextDtos.TimetableData;
import com.smartcampus.ai.AiDtos.ChatResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ChatDataRoutingTest {

    private static final String PASSWORD = "Campus2026!";
    private static final String ETUDIANT = "etudiant@smartcampus.ma";
    private static final String ETUDIANT2 = "etudiant2@smartcampus.ma";
    private static final String ADMIN = "admin@smartcampus.ma";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AiServiceClient aiServiceClient;

    @Test
    void roomAvailabilityForwardsMinimalLiveContextAndClaimsConversation() throws Exception {
        String message = "Quelles salles sont libres demain de 10h à 12h ?";
        UUID conversationId = UUID.randomUUID();
        when(aiServiceClient.chat(eq(message), isNull(), any(ChatContext.class), isNull()))
                .thenReturn(new ChatResponse(
                        "La salle A1 est libre sur ce créneau.", "gemini-helium", conversationId));

        mockMvc.perform(chatRequest(token(ETUDIANT), message, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("La salle A1 est libre sur ce créneau."))
                .andExpect(jsonPath("$.model").value("gemini-helium"))
                .andExpect(jsonPath("$.conversation_id").value(conversationId.toString()));

        ArgumentCaptor<ChatContext> contextCaptor = ArgumentCaptor.forClass(ChatContext.class);
        verify(aiServiceClient).chat(eq(message), isNull(), contextCaptor.capture(), isNull());
        ChatContext context = contextCaptor.getValue();
        assertThat(context.intent()).isEqualTo("ROOM_AVAILABILITY");
        LocalDateTime debut = LocalDate.now().plusDays(1).atTime(LocalTime.of(10, 0));
        LocalDateTime fin = LocalDate.now().plusDays(1).atTime(LocalTime.of(12, 0));
        assertThat(context.data()).isInstanceOf(RoomAvailabilityData.class);
        RoomAvailabilityData data = (RoomAvailabilityData) context.data();
        assertThat(data.debut()).isEqualTo(debut);
        assertThat(data.fin()).isEqualTo(fin);
        assertThat(data.salles()).isNotEmpty();
        assertThat(data.salles()).anySatisfy(room -> assertThat(room.code()).isEqualTo("A1"));
        assertThat(data.salles()).anySatisfy(room -> assertThat(room.code()).isEqualTo("Info 1"));

        String json = objectMapper.writeValueAsString(context);
        assertNoPrivateFields(json);
        verify(aiServiceClient, never()).chat(eq(message), any());
        verify(aiServiceClient, never()).createConversation();
    }

    @Test
    void equipmentAvailabilityForwardsOnlyMinimalActiveEquipmentContext() throws Exception {
        String message = "Quels vidéoprojecteurs sont disponibles demain de 10h à 12h ?";
        UUID conversationId = UUID.randomUUID();
        when(aiServiceClient.chat(eq(message), isNull(), any(ChatContext.class), isNull()))
                .thenReturn(new ChatResponse("Le Data Show DS-01 est disponible.", "gemini-helium",
                        conversationId));

        mockMvc.perform(chatRequest(token(ETUDIANT), message, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation_id").value(conversationId.toString()));

        ArgumentCaptor<ChatContext> contextCaptor = ArgumentCaptor.forClass(ChatContext.class);
        verify(aiServiceClient).chat(eq(message), isNull(), contextCaptor.capture(), isNull());
        ChatContext context = contextCaptor.getValue();
        assertThat(context.intent()).isEqualTo("EQUIPMENT_AVAILABILITY");
        assertThat(context.data()).isInstanceOf(EquipmentAvailabilityData.class);
        EquipmentAvailabilityData data = (EquipmentAvailabilityData) context.data();
        assertThat(data.equipements()).hasSize(1);
        assertThat(data.equipements().get(0).code()).isEqualTo("DS-01");
        assertThat(data.equipements().get(0).nom()).isEqualTo("Data Show");
        assertThat(data.equipements().get(0).quantiteTotale()).isEqualTo(8);
        assertThat(data.equipements().get(0).disponible()).isTrue();

        String json = objectMapper.writeValueAsString(context);
        assertThat(json).doesNotContain(
                "\"id\":",
                "\"description\":",
                "\"actif\":",
                "\"demandesEnAttente\":",
                "\"demandeurNom\":");
        assertThat(json).doesNotContain("Vidéoprojecteur portable HDMI");
    }

    @Test
    void myReservationsAndTimetableUseAuthenticatedPersonalContexts() throws Exception {
        String token = token(ETUDIANT);
        UUID reservationsConversation = UUID.randomUUID();
        String reservationsMessage = "Quelles sont mes réservations ?";
        when(aiServiceClient.chat(eq(reservationsMessage), isNull(), any(ChatContext.class), isNull()))
                .thenReturn(new ChatResponse("Voici vos réservations.", "gemini-helium",
                        reservationsConversation));

        mockMvc.perform(chatRequest(token, reservationsMessage, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation_id").value(reservationsConversation.toString()));

        ArgumentCaptor<ChatContext> reservationsCaptor = ArgumentCaptor.forClass(ChatContext.class);
        verify(aiServiceClient).chat(eq(reservationsMessage), isNull(),
                reservationsCaptor.capture(), isNull());
        ChatContext reservationsContext = reservationsCaptor.getValue();
        assertThat(reservationsContext.intent()).isEqualTo("MY_RESERVATIONS");
        assertThat(reservationsContext.data()).isInstanceOf(MyReservationsData.class);
        assertNoPrivateFields(objectMapper.writeValueAsString(reservationsContext));

        UUID timetableConversation = UUID.randomUUID();
        String timetableMessage = "Mon emploi du temps de demain";
        when(aiServiceClient.chat(eq(timetableMessage), isNull(), any(ChatContext.class), isNull()))
                .thenReturn(new ChatResponse("Voici votre emploi du temps.", "gemini-helium",
                        timetableConversation));

        mockMvc.perform(chatRequest(token, timetableMessage, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation_id").value(timetableConversation.toString()));

        ArgumentCaptor<ChatContext> timetableCaptor = ArgumentCaptor.forClass(ChatContext.class);
        verify(aiServiceClient).chat(eq(timetableMessage), isNull(), timetableCaptor.capture(), isNull());
        ChatContext timetableContext = timetableCaptor.getValue();
        assertThat(timetableContext.intent()).isEqualTo("MY_TIMETABLE");
        assertThat(timetableContext.data()).isInstanceOf(TimetableData.class);
        assertNoPrivateFields(objectMapper.writeValueAsString(timetableContext));
    }

    @Test
    void clarificationIsSentAsDirectReplyWithoutContextOrLegacyCall() throws Exception {
        String message = "Quelles salles sont libres ?";
        UUID conversationId = UUID.randomUUID();
        when(aiServiceClient.chat(eq(message), isNull(), isNull(), anyString()))
                .thenReturn(new ChatResponse(
                        "Précisez la date et les heures du créneau.",
                        "gemini-helium", conversationId));

        mockMvc.perform(chatRequest(token(ETUDIANT), message, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Précisez la date et les heures du créneau."))
                .andExpect(jsonPath("$.conversation_id").value(conversationId.toString()));

        ArgumentCaptor<String> directReplyCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiServiceClient).chat(eq(message), isNull(), isNull(), directReplyCaptor.capture());
        assertThat(directReplyCaptor.getValue()).contains("Précisez", "date", "heures");
        verify(aiServiceClient, never()).chat(eq(message), any());
        verify(aiServiceClient, never()).chat(eq(message), isNull(), any(ChatContext.class), any());
    }

    @Test
    void ambiguousQueryIsSentAsDirectClarificationWithoutContext() throws Exception {
        String message = "Une salle avec un data show est-elle libre demain de 10h à 12h ?";
        UUID conversationId = UUID.randomUUID();
        when(aiServiceClient.chat(eq(message), isNull(), isNull(), anyString()))
                .thenReturn(new ChatResponse(
                        "Votre demande peut concerner plusieurs sujets.", "gemini-helium", conversationId));

        mockMvc.perform(chatRequest(token(ETUDIANT), message, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation_id").value(conversationId.toString()));

        ArgumentCaptor<String> directReplyCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiServiceClient).chat(eq(message), isNull(), isNull(), directReplyCaptor.capture());
        assertThat(directReplyCaptor.getValue()).contains("plusieurs sujets", "préciser");
        verify(aiServiceClient, never()).chat(eq(message), isNull(), any(ChatContext.class), any());
        verify(aiServiceClient, never()).chat(eq(message), any());
    }

    @Test
    void adminNextCourseIsDeterministicNotApplicableReply() throws Exception {
        String message = "Quel est mon prochain cours ?";
        UUID conversationId = UUID.randomUUID();
        when(aiServiceClient.chat(eq(message), isNull(), isNull(), anyString()))
                .thenReturn(new ChatResponse(
                        "La recherche du prochain cours n'est pas applicable aux comptes administrateurs.",
                        "gemini-helium", conversationId));

        mockMvc.perform(chatRequest(token(ADMIN), message, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation_id").value(conversationId.toString()));

        ArgumentCaptor<String> directReplyCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiServiceClient).chat(eq(message), isNull(), isNull(), directReplyCaptor.capture());
        assertThat(directReplyCaptor.getValue()).contains("administrateur");
        verify(aiServiceClient, never()).chat(eq(message), isNull(), any(ChatContext.class), any());
        verify(aiServiceClient, never()).chat(eq(message), any());
    }

    @Test
    void directReplyConversationOwnershipIsPreservedForExistingConversation() throws Exception {
        UUID conversationId = UUID.randomUUID();
        String owner = token(ETUDIANT);
        String other = token(ETUDIANT2);
        String message = "Quelles salles sont libres ?";
        when(aiServiceClient.chat(eq(message), isNull(), isNull(), anyString()))
                .thenReturn(new ChatResponse("Précisez la date et les heures du créneau.",
                        "gemini-helium", conversationId));
        when(aiServiceClient.chat(eq(message), eq(conversationId), isNull(), anyString()))
                .thenReturn(new ChatResponse("Précisez la date et les heures du créneau.",
                        "gemini-helium", conversationId));

        mockMvc.perform(chatRequest(owner, message, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation_id").value(conversationId.toString()));
        mockMvc.perform(chatRequest(owner, message, conversationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation_id").value(conversationId.toString()));

        verify(aiServiceClient).chat(eq(message), isNull(), isNull(), anyString());
        verify(aiServiceClient).chat(eq(message), eq(conversationId), isNull(), anyString());

        mockMvc.perform(chatRequest(other, message, conversationId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Conversation introuvable."));

        verify(aiServiceClient).chat(eq(message), eq(conversationId), isNull(), anyString());
        verify(aiServiceClient, never()).createConversation();
    }

    @Test
    void generalChatStillUsesLegacyChatCallWithoutContext() throws Exception {
        UUID conversationId = UUID.randomUUID();
        when(aiServiceClient.chat("Bonjour", null))
                .thenReturn(new ChatResponse("Bonjour !", "gemini-helium", conversationId));

        mockMvc.perform(chatRequest(token(ETUDIANT), "Bonjour", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Bonjour !"))
                .andExpect(jsonPath("$.conversation_id").value(conversationId.toString()));

        verify(aiServiceClient).chat("Bonjour", null);
        verify(aiServiceClient, never()).chat(eq("Bonjour"), isNull(),
                any(ChatContext.class), any());
        verify(aiServiceClient, never()).chat(eq("Bonjour"), isNull(), isNull(), anyString());
    }

    @Test
    void unauthenticatedDataQueryNeverCallsAiService() throws Exception {
        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("message", "Quelles salles sont libres demain de 10h à 12h ?"))))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(aiServiceClient);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder chatRequest(
            String token, String message, UUID conversationId) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", message);
        if (conversationId != null) {
            body.put("conversation_id", conversationId.toString());
        }
        return post("/api/chat")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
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

    private static void assertNoPrivateFields(String json) {
        assertThat(json).doesNotContain(
                "\"id\":",
                "\"salleId\":",
                "\"equipementId\":",
                "\"departementId\":",
                "\"demandeurId\":",
                "\"demandeurNom\":",
                "\"motif\":",
                "\"raisonRefus\":",
                "\"raisonAnnulation\":",
                "\"creeLe\":",
                "\"description\":",
                "\"demandesEnAttente\":");
    }
}
