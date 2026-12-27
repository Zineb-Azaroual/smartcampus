package com.smartcampus.ai;

import com.smartcampus.ai.AiDtos.ChatResponse;
import com.smartcampus.ai.AiDtos.ConversationResponse;
import com.smartcampus.common.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.UUID;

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
