package com.smartcampus.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * NT-07 : une notification arrive en temps réel au seul utilisateur concerné.
 * Base H2 séparée pour ne pas partager les données avec les autres classes de test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:smartcampus-ws;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
class NotificationWebSocketTest {

    @LocalServerPort
    int port;
    @Autowired
    ObjectMapper json;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<StompSession> sessions = new ArrayList<>();

    @AfterEach
    void fermer() {
        sessions.forEach(s -> {
            if (s.isConnected()) {
                s.disconnect();
            }
        });
    }

    @Test
    void laNotificationNArriveQuASonDestinataire() throws Exception {
        String prof = login("prof.bennani@smartcampus.ma");
        String autre = login("prof.idrissi@smartcampus.ma");
        BlockingQueue<JsonNode> recuParProf = abonner(prof);
        BlockingQueue<JsonNode> recuParAutre = abonner(autre);

        long salle = salleId(prof, "C3");
        LocalDateTime debut = LocalDate.now().plusYears(2).atTime(10, 0);
        String body = json.writeValueAsString(java.util.Map.of("salleId", salle, "debut", debut.toString(),
                "fin", debut.plusHours(1).toString(), "type", "EVENEMENT", "motif", "Réunion"));
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(uri("/api/reservations"))
                .header("Authorization", "Bearer " + prof).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(201);

        JsonNode notif = recuParProf.poll(5, TimeUnit.SECONDS);
        assertThat(notif).as("reçu en moins de 5 s").isNotNull();
        assertThat(notif.get("type").asText()).isEqualTo("CONFIRMATION_RESERVATION");
        assertThat(notif.get("message").asText()).contains("C3");

        assertThat(recuParAutre.poll(1, TimeUnit.SECONDS)).as("l'autre utilisateur ne reçoit rien").isNull();
    }

    @Test
    void connexionSansJetonRefusee() {
        assertThatThrownBy(() -> connecter(null).get(5, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class);
        assertThatThrownBy(() -> connecter("jeton-invalide").get(5, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class);
    }

    private BlockingQueue<JsonNode> abonner(String token) throws Exception {
        StompSession session = connecter(token).get(5, TimeUnit.SECONDS);
        sessions.add(session);
        BlockingQueue<JsonNode> recus = new LinkedBlockingQueue<>();
        session.subscribe("/user/queue/notifications", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return JsonNode.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                recus.add((JsonNode) payload);
            }
        });
        Thread.sleep(300); // laisse l'abonnement s'enregistrer côté serveur
        return recus;
    }

    private java.util.concurrent.CompletableFuture<StompSession> connecter(String token) {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
        StompHeaders connect = new StompHeaders();
        if (token != null) {
            connect.add("Authorization", "Bearer " + token);
        }
        return client.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(), connect,
                new StompSessionHandlerAdapter() {
                });
    }

    private String login(String email) throws Exception {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(uri("/api/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("email=" + email + "&password=Campus2026!")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(200);
        return json.readTree(r.body()).get("token").asText();
    }

    private long salleId(String token, String code) throws Exception {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(uri("/api/salles"))
                .header("Authorization", "Bearer " + token).build(), HttpResponse.BodyHandlers.ofString());
        for (JsonNode s : json.readTree(r.body())) {
            if (s.get("code").asText().equals(code)) {
                return s.get("id").asLong();
            }
        }
        throw new AssertionError("Salle absente : " + code);
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
