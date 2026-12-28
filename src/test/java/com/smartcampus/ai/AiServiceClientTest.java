package com.smartcampus.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcampus.ai.AiContextDtos.ChatContext;
import com.smartcampus.ai.AiContextDtos.NextCourseData;
import com.smartcampus.ai.AiContextDtos.RoomAvailabilityData;
import com.smartcampus.ai.AiContextDtos.RoomSummary;
import com.smartcampus.ai.AiDtos.ChatResponse;
import com.smartcampus.ai.AiDtos.ConversationResponse;
import com.smartcampus.common.ApiException;
import com.smartcampus.config.AiConfig;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AiServiceClientTest {

    private static final String BASE_URL = "http://ai-service.test";

    private MockRestServiceServer server;
    private AiServiceClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new AiServiceClient(builder.build());
    }

    @Test
    void chatForwardsMessageAndConversationId() {
        UUID conversationId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/api/v1/chat"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"message":"Bonjour","conversation_id":"%s"}
                        """.formatted(conversationId), false))
                .andRespond(withSuccess("""
                        {"reply":"Salut","model":"gemini-helium","conversation_id":"%s"}
                        """.formatted(conversationId), MediaType.APPLICATION_JSON));

        ChatResponse response = client.chat("Bonjour", conversationId);

        assertThat(response.reply()).isEqualTo("Salut");
        assertThat(response.model()).isEqualTo("gemini-helium");
        assertThat(response.conversationId()).isEqualTo(conversationId);
        server.verify();
    }

    @Test
    void chatWithoutConversationIdStartsNewConversation() {
        UUID conversationId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/api/v1/chat"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.message").value("Nouveau"))
                .andExpect(content().json("""
                        {"message":"Nouveau","conversation_id":null}
                        """, false))
                .andRespond(withSuccess("""
                        {"reply":"Bienvenue","model":"gemini-helium","conversation_id":"%s"}
                        """.formatted(conversationId), MediaType.APPLICATION_JSON));

        ChatResponse response = client.chat("Nouveau", null);

        assertThat(response.conversationId()).isEqualTo(conversationId);
        server.verify();
    }

    @Test
    void chatForwardsContextRequestWithoutDirectReply() {
        UUID conversationId = UUID.randomUUID();
        LocalDateTime generatedAt = LocalDateTime.of(2026, 3, 10, 9, 0);
        ChatContext context = new ChatContext(
                "ROOM_AVAILABILITY",
                generatedAt,
                new RoomAvailabilityData(
                        LocalDateTime.of(2026, 3, 11, 10, 0),
                        LocalDateTime.of(2026, 3, 11, 12, 0),
                        "SALLE_COURS",
                        "Électrique",
                        40,
                        List.of(new RoomSummary("A1", "SALLE_COURS", 40, "Électrique", true))));
        server.expect(requestTo(BASE_URL + "/api/v1/chat"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.message").value("Salles libres"))
                .andExpect(jsonPath("$.conversation_id").value(conversationId.toString()))
                .andExpect(jsonPath("$.context.intent").value("ROOM_AVAILABILITY"))
                .andExpect(jsonPath("$.context.generated_at")
                        .value(org.hamcrest.Matchers.notNullValue()))
                .andExpect(jsonPath("$.context.data.salles[0].code").value("A1"))
                .andExpect(jsonPath("$.direct_reply").doesNotExist())
                .andRespond(withSuccess("""
                        {"reply":"La salle A1 est libre.","model":"gemini-helium","conversation_id":"%s"}
                        """.formatted(conversationId), MediaType.APPLICATION_JSON));

        ChatResponse response = client.chat("Salles libres", conversationId, context, null);

        assertThat(response.reply()).isEqualTo("La salle A1 est libre.");
        server.verify();
    }

    @Test
    void chatSerializesNextCourseDateTimeFieldsAsIsoStrings() throws Exception {
        UUID conversationId = UUID.randomUUID();
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer httpServer = HttpServer.create(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        httpServer.createContext("/api/v1/chat", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8));
            byte[] response = """
                    {"reply":"Votre prochain cours est en A1.","model":"gemini-helium","conversation_id":"%s"}
                    """.formatted(conversationId).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(response);
            }
        });
        httpServer.start();
        try {
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(
                            JacksonAutoConfiguration.class, AiConfig.class))
                    .withPropertyValues(
                            "smartcampus.ai.base-url=http://127.0.0.1:"
                                    + httpServer.getAddress().getPort(),
                            "smartcampus.ai.connect-timeout-ms=2000",
                            "smartcampus.ai.read-timeout-ms=2000")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        AiServiceClient productionClient = context.getBean(AiServiceClient.class);
                        ChatContext chatContext = new ChatContext(
                                "NEXT_COURSE",
                                LocalDateTime.of(2026, 3, 10, 9, 0),
                                new NextCourseData(
                                        "A1",
                                        LocalDateTime.of(2026, 3, 11, 10, 0),
                                        LocalDateTime.of(2026, 3, 11, 12, 0),
                                        "COURS",
                                        "CONFIRMEE",
                                        "INFO-2"));

                        ChatResponse response = productionClient.chat(
                                "Quel est mon prochain cours ?",
                                conversationId,
                                chatContext,
                                null);

                        assertThat(response.reply())
                                .isEqualTo("Votre prochain cours est en A1.");
                    });
        } finally {
            httpServer.stop(0);
        }

        JsonNode payload = new ObjectMapper().readTree(requestBody.get());
        assertThat(payload.at("/context/generated_at").isTextual()).isTrue();
        assertThat(payload.at("/context/generated_at").asText())
                .isEqualTo("2026-03-10T09:00:00");
        assertThat(payload.at("/context/data/debut").isTextual()).isTrue();
        assertThat(payload.at("/context/data/debut").asText())
                .isEqualTo("2026-03-11T10:00:00");
        assertThat(payload.at("/context/data/fin").isTextual()).isTrue();
        assertThat(payload.at("/context/data/fin").asText())
                .isEqualTo("2026-03-11T12:00:00");
        assertThat(payload.has("direct_reply")).isFalse();
    }

    @Test
    void chatForwardsDirectReplyWithoutContext() {
        UUID conversationId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/api/v1/chat"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.message").value("Quelles salles ?"))
                .andExpect(jsonPath("$.conversation_id").value(conversationId.toString()))
                .andExpect(jsonPath("$.direct_reply").value("Précisez la date et les heures."))
                .andExpect(jsonPath("$.context").doesNotExist())
                .andRespond(withSuccess("""
                        {"reply":"Précisez la date et les heures.","model":"gemini-helium","conversation_id":"%s"}
                        """.formatted(conversationId), MediaType.APPLICATION_JSON));

        ChatResponse response = client.chat(
                "Quelles salles ?", conversationId, null, "Précisez la date et les heures.");

        assertThat(response.reply()).isEqualTo("Précisez la date et les heures.");
        assertThat(response.conversationId()).isEqualTo(conversationId);
        server.verify();
    }

    @Test
    void chatRejectsBothContextAndDirectReplyBeforeCallingService() {
        ChatContext context = new ChatContext(
                "MY_RESERVATIONS",
                LocalDateTime.of(2026, 3, 10, 9, 0),
                new AiContextDtos.MyReservationsData(List.of(), List.of()));

        assertThatThrownBy(() -> client.chat("Bonjour", null, context, "Réponse directe"))
                .isInstanceOf(IllegalArgumentException.class);
        server.verify();
    }

    @Test
    void chatWithoutContextOrDirectReplyStillUsesLegacyRequestShape() {
        UUID conversationId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/api/v1/chat"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"message":"Bonjour","conversation_id":null}
                        """, false))
                .andRespond(withSuccess("""
                        {"reply":"Salut","model":"gemini-helium","conversation_id":"%s"}
                        """.formatted(conversationId), MediaType.APPLICATION_JSON));

        ChatResponse response = client.chat("Bonjour", null);

        assertThat(response.reply()).isEqualTo("Salut");
        server.verify();
    }

    @Test
    void createGetAndDeleteConversationUseExpectedRoutes() {
        UUID conversationId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/api/v1/conversations"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"conversation_id":"%s","messages":[],"message_count":0}
                        """.formatted(conversationId), MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE_URL + "/api/v1/conversations/" + conversationId))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"conversation_id":"%s","messages":[
                          {"role":"user","content":"Bonjour"},
                          {"role":"assistant","content":"Salut"}
                        ],"message_count":2}
                        """.formatted(conversationId), MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE_URL + "/api/v1/conversations/" + conversationId))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        ConversationResponse created = client.createConversation();
        ConversationResponse history = client.getConversation(conversationId);
        client.deleteConversation(conversationId);

        assertThat(created.conversationId()).isEqualTo(conversationId);
        assertThat(created.messages()).isEmpty();
        assertThat(created.messageCount()).isZero();
        assertThat(history.messages()).hasSize(2);
        assertThat(history.messages().get(0).role()).isEqualTo("user");
        assertThat(history.messages().get(1).content()).isEqualTo("Salut");
        assertThat(history.messageCount()).isEqualTo(2);
        server.verify();
    }

    @Test
    void mapsNotFoundToConversationNotFound() {
        UUID conversationId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/api/v1/conversations/" + conversationId))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"error":{"code":"conversation_not_found","message":"missing"}}
                                """));

        assertThatThrownBy(() -> client.getConversation(conversationId))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.getMessage()).isEqualTo("Conversation introuvable.");
                });
        server.verify();
    }

    @Test
    void mapsRateLimitUpstreamAndConfigurationErrors() {
        UUID conversationId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/api/v1/chat"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(BASE_URL + "/api/v1/chat"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        server.expect(requestTo(BASE_URL + "/api/v1/conversations/" + conversationId))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo(BASE_URL + "/api/v1/conversations/" + conversationId))
                .andRespond(withStatus(HttpStatus.GATEWAY_TIMEOUT));

        assertStatus(() -> client.chat("Hello", conversationId), HttpStatus.TOO_MANY_REQUESTS);
        assertStatus(() -> client.chat("Hello", conversationId), HttpStatus.BAD_GATEWAY);
        assertStatus(() -> client.getConversation(conversationId), HttpStatus.SERVICE_UNAVAILABLE);
        assertStatus(() -> client.getConversation(conversationId), HttpStatus.GATEWAY_TIMEOUT);
        server.verify();
    }

    @Test
    void mapsConnectionTimeoutAndUnavailableErrors() {
        server.expect(requestTo(BASE_URL + "/api/v1/conversations"))
                .andRespond(withException(new SocketTimeoutException("read timed out")));
        server.expect(requestTo(BASE_URL + "/api/v1/conversations"))
                .andRespond(withException(new ConnectException("connection refused")));
        server.expect(requestTo(BASE_URL + "/api/v1/conversations"))
                .andRespond(withSuccess("not-json", MediaType.APPLICATION_JSON));

        assertStatus(client::createConversation, HttpStatus.GATEWAY_TIMEOUT);
        assertStatus(client::createConversation, HttpStatus.SERVICE_UNAVAILABLE);
        assertStatus(client::createConversation, HttpStatus.BAD_GATEWAY);
        server.verify();
    }

    @Test
    void rejectsInvalidUpstreamPayloads() {
        server.expect(requestTo(BASE_URL + "/api/v1/chat"))
                .andRespond(withSuccess("""
                        {"reply":"Salut","model":"gemini-helium"}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE_URL + "/api/v1/conversations"))
                .andRespond(withSuccess("""
                        {"conversation_id":"%s","messages":null,"message_count":0}
                        """.formatted(UUID.randomUUID()), MediaType.APPLICATION_JSON));

        assertStatus(() -> client.chat("Hello", null), HttpStatus.BAD_GATEWAY);
        assertStatus(client::createConversation, HttpStatus.BAD_GATEWAY);
        server.verify();
    }

    private static void assertStatus(ThrowingCall call, HttpStatus expected) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.status()).isEqualTo(expected));
    }

    @FunctionalInterface
    private interface ThrowingCall {
        Object run();
    }
}
